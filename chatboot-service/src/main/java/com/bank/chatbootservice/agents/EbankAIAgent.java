package com.bank.chatbootservice.agents;

import com.bank.chatbootservice.security.McpUserTokenContext;
import io.modelcontextprotocol.client.McpSyncClient;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.chat.client.ChatClientRequest;
import org.springframework.ai.chat.client.ChatClientResponse;
import org.springframework.ai.chat.client.advisor.MessageChatMemoryAdvisor;
import org.springframework.ai.chat.client.advisor.api.CallAdvisor;
import org.springframework.ai.chat.client.advisor.api.CallAdvisorChain;
import org.springframework.ai.chat.memory.ChatMemory;
import org.springframework.ai.tool.ToolCallbackProvider;
import org.springframework.core.Ordered;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

import java.util.List;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

@Service
public class EbankAIAgent {

    private final ChatClient chatClient;
    private final List<McpSyncClient> mcpClients;
    private final McpUserTokenContext mcpUserTokenContext;
    private final Set<McpSyncClient> initializedMcpClients = ConcurrentHashMap.newKeySet();

    public EbankAIAgent(
            ChatClient.Builder chatClient,
            ChatMemory chatMemory,
            ToolCallbackProvider tools,
            List<McpSyncClient> mcpClients,
            McpUserTokenContext mcpUserTokenContext) {
        this.chatClient = chatClient
                .defaultSystem("""
                        You are an AI Banking Assistant.
                        You must ONLY answer questions related to customers, accounts, and transactions using the provided tools and context.
                        For any question outside of this banking context (customers, accounts, transactions) or if the information is not provided by the context/tools, you must strictly reply: "I don't know".
                        """)
                .defaultAdvisors(
                        MessageChatMemoryAdvisor.builder(chatMemory).build(),
                        stripReasoningAdvisor()
                )
                .defaultTools(tools)
                .build();
        this.mcpClients = List.copyOf(mcpClients);
        this.mcpUserTokenContext = mcpUserTokenContext;
    }

    public String chat(String query, String subject, String conversationId, String accessToken) {
        String scopedConversationId = scopedConversationId(subject, conversationId);
        return mcpUserTokenContext.withAccessToken(accessToken, () -> {
            initializeMcpClients();
            return chatClient.prompt(query)
                    .advisors(a -> a.param(ChatMemory.CONVERSATION_ID, scopedConversationId))
                    .call()
                    .content();
        });
    }

    static String scopedConversationId(String subject, String requestedConversationId) {
        if (!StringUtils.hasText(subject)) {
            throw new IllegalArgumentException("Authenticated user subject must not be empty");
        }
        String conversationId = StringUtils.hasText(requestedConversationId)
                ? requestedConversationId
                : "default";
        return subject.length() + ":" + subject + ":" + conversationId;
    }

    private void initializeMcpClients() {
        for (McpSyncClient mcpClient : this.mcpClients) {
            if (this.initializedMcpClients.contains(mcpClient)) {
                continue;
            }
            synchronized (mcpClient) {
                if (!this.initializedMcpClients.contains(mcpClient)) {
                    mcpClient.initialize();
                    this.initializedMcpClients.add(mcpClient);
                }
            }
        }
    }

    private CallAdvisor stripReasoningAdvisor() {
        return new CallAdvisor() {
            @Override
            public String getName() {
                return "StripReasoningMetadataAdvisor";
            }

            @Override
            public int getOrder() {
                return Ordered.LOWEST_PRECEDENCE - 1;
            }

            @Override
            public ChatClientResponse adviseCall(ChatClientRequest request, CallAdvisorChain chain) {
                request.prompt().getInstructions().forEach(m -> {
                    m.getMetadata().remove("reasoningContent");
                    m.getMetadata().remove("reasoning_content");
                    m.getMetadata().remove("reasoning");
                });
                ChatClientResponse response = chain.nextCall(request);
                if (response.chatResponse() != null) {
                    response.chatResponse().getResults().forEach(r -> {
                        r.getOutput().getMetadata().remove("reasoningContent");
                        r.getOutput().getMetadata().remove("reasoning_content");
                        r.getOutput().getMetadata().remove("reasoning");
                    });
                }
                return response;
            }
        };
    }
}
