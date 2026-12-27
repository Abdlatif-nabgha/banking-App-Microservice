package com.bank.chatbootservice.config;

import com.bank.chatbootservice.security.McpUserTokenContext;
import io.modelcontextprotocol.client.McpClient;
import io.modelcontextprotocol.client.transport.customizer.McpSyncHttpClientRequestCustomizer;
import org.springframework.security.oauth2.client.AuthorizedClientServiceOAuth2AuthorizedClientManager;
import org.springframework.security.oauth2.client.OAuth2AuthorizeRequest;
import org.springframework.security.oauth2.client.OAuth2AuthorizedClient;
import org.springframework.security.oauth2.client.OAuth2AuthorizedClientManager;
import org.springframework.security.oauth2.client.OAuth2AuthorizedClientProviderBuilder;
import org.springframework.security.oauth2.client.OAuth2AuthorizedClientService;
import org.springframework.security.oauth2.client.registration.ClientRegistrationRepository;
import org.springframework.ai.mcp.customizer.McpClientCustomizer;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
public class McpClientSecurityConfig {

    private static final String SERVICE_REGISTRATION_ID = "chatboot-service";
    private static final String SERVICE_PRINCIPAL = "chatboot-service";

    @Bean
    OAuth2AuthorizedClientManager authorizedClientManager(
            ClientRegistrationRepository clientRegistrationRepository,
            OAuth2AuthorizedClientService authorizedClientService) {
        var clientProvider = OAuth2AuthorizedClientProviderBuilder.builder()
                .clientCredentials()
                .build();
        var authorizedClientManager = new AuthorizedClientServiceOAuth2AuthorizedClientManager(
                clientRegistrationRepository, authorizedClientService);
        authorizedClientManager.setAuthorizedClientProvider(clientProvider);
        return authorizedClientManager;
    }

    @Bean
    McpClientCustomizer<McpClient.SyncSpec> userTokenMcpContextCustomizer(McpUserTokenContext tokenContext) {
        return (name, clientSpec) -> clientSpec.transportContextProvider(tokenContext::transportContext);
    }

    @Bean
    McpSyncHttpClientRequestCustomizer userTokenMcpRequestCustomizer(
            McpUserTokenContext tokenContext,
            OAuth2AuthorizedClientManager authorizedClientManager) {
        return (request, method, uri, body, transportContext) -> {
            if (tokenContext.containsAccessToken(transportContext)) {
                request.header("Authorization", "Bearer " + tokenContext.accessToken(transportContext));
                return;
            }

            OAuth2AuthorizeRequest authorizeRequest = OAuth2AuthorizeRequest
                    .withClientRegistrationId(SERVICE_REGISTRATION_ID)
                    .principal(SERVICE_PRINCIPAL)
                    .build();
            OAuth2AuthorizedClient authorizedClient = authorizedClientManager.authorize(authorizeRequest);
            if (authorizedClient == null || authorizedClient.getAccessToken() == null) {
                throw new IllegalStateException("Unable to authorize chatboot-service MCP request");
            }
            request.header("Authorization", "Bearer " + authorizedClient.getAccessToken().getTokenValue());
        };
    }
}
