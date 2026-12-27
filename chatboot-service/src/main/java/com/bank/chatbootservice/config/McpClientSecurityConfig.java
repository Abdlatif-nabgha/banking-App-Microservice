package com.bank.chatbootservice.config;

import com.bank.chatbootservice.security.McpUserTokenContext;
import io.modelcontextprotocol.client.McpClient;
import io.modelcontextprotocol.client.transport.customizer.McpSyncHttpClientRequestCustomizer;
import org.springframework.ai.mcp.customizer.McpClientCustomizer;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.util.StringUtils;

@Configuration
public class McpClientSecurityConfig {

    @Bean
    McpClientCustomizer<McpClient.SyncSpec> userTokenMcpContextCustomizer(McpUserTokenContext tokenContext) {
        return (name, clientSpec) -> clientSpec.transportContextProvider(tokenContext::transportContext);
    }

    @Bean
    McpSyncHttpClientRequestCustomizer userTokenMcpRequestCustomizer() {
        return (request, method, uri, body, transportContext) -> {
            Object token = transportContext.get(McpUserTokenContext.ACCESS_TOKEN_CONTEXT_KEY);
            if (!(token instanceof String accessToken) || !StringUtils.hasText(accessToken)) {
                throw new IllegalStateException("Authenticated user token is required for MCP requests");
            }
            request.header("Authorization", "Bearer " + accessToken);
        };
    }
}
