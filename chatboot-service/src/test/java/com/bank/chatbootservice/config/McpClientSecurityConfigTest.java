package com.bank.chatbootservice.config;

import com.bank.chatbootservice.security.McpUserTokenContext;
import io.modelcontextprotocol.client.transport.customizer.McpSyncHttpClientRequestCustomizer;
import io.modelcontextprotocol.common.McpTransportContext;
import org.junit.jupiter.api.Test;
import org.springframework.security.oauth2.client.OAuth2AuthorizeRequest;
import org.springframework.security.oauth2.client.OAuth2AuthorizedClient;
import org.springframework.security.oauth2.client.OAuth2AuthorizedClientManager;
import org.springframework.security.oauth2.client.registration.ClientRegistration;
import org.springframework.security.oauth2.core.AuthorizationGrantType;
import org.springframework.security.oauth2.core.ClientAuthenticationMethod;
import org.springframework.security.oauth2.core.OAuth2AccessToken;

import java.net.URI;
import java.net.http.HttpRequest;
import java.time.Instant;
import java.util.Map;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class McpClientSecurityConfigTest {

    private final McpClientSecurityConfig configuration = new McpClientSecurityConfig();
    private final McpUserTokenContext tokenContext = new McpUserTokenContext();

    @Test
    void serviceIdentityIsUsedWhenThereIsNoEmployeeContext() {
        var authorizeRequest = new AtomicReference<OAuth2AuthorizeRequest>();
        OAuth2AuthorizedClientManager authorizedClientManager = request -> {
            authorizeRequest.set(request);
            return authorizedClient("chatboot-service-token");
        };
        McpSyncHttpClientRequestCustomizer customizer = requestCustomizer(authorizedClientManager);
        HttpRequest.Builder request = HttpRequest.newBuilder(URI.create("http://customer/mcp"));

        customizer.customize(request, "POST", URI.create("http://customer/mcp"), null, McpTransportContext.EMPTY);

        assertThat(request.build().headers().firstValue("Authorization"))
                .contains("Bearer chatboot-service-token");
        assertThat(authorizeRequest.get().getClientRegistrationId()).isEqualTo("chatboot-service");
        assertThat(authorizeRequest.get().getPrincipal().getName()).isEqualTo("chatboot-service");
    }

    @Test
    void employeeTokenTakesPrecedenceEvenWhenInvalid() {
        OAuth2AuthorizedClientManager authorizedClientManager = request -> {
            throw new AssertionError("Service token must not replace an employee token");
        };
        McpSyncHttpClientRequestCustomizer customizer = requestCustomizer(authorizedClientManager);
        HttpRequest.Builder request = HttpRequest.newBuilder(URI.create("http://customer/mcp"));

        customizer.customize(request, "POST", URI.create("http://customer/mcp"), null,
                tokenContext("expired-employee-token"));

        assertThat(request.build().headers().firstValue("Authorization"))
                .contains("Bearer expired-employee-token");
    }

    @Test
    void eachEmployeeRequestUsesItsOwnToken() {
        OAuth2AuthorizedClientManager authorizedClientManager = request -> {
            throw new AssertionError("Employee requests must not use the service identity");
        };
        McpSyncHttpClientRequestCustomizer customizer = requestCustomizer(authorizedClientManager);
        HttpRequest.Builder tellerRequest = HttpRequest.newBuilder(URI.create("http://customer/mcp"));
        HttpRequest.Builder auditorRequest = HttpRequest.newBuilder(URI.create("http://account/mcp"));

        customizer.customize(tellerRequest, "POST", URI.create("http://customer/mcp"), null,
                tokenContext("teller-jwt"));
        customizer.customize(auditorRequest, "POST", URI.create("http://account/mcp"), null,
                tokenContext("auditor-jwt"));

        assertThat(tellerRequest.build().headers().firstValue("Authorization")).contains("Bearer teller-jwt");
        assertThat(auditorRequest.build().headers().firstValue("Authorization")).contains("Bearer auditor-jwt");
    }

    @Test
    void malformedPresentEmployeeTokenFailsWithoutServiceFallback() {
        OAuth2AuthorizedClientManager authorizedClientManager = request -> {
            throw new AssertionError("Service token must not replace a malformed employee token");
        };
        McpSyncHttpClientRequestCustomizer customizer = requestCustomizer(authorizedClientManager);
        HttpRequest.Builder request = HttpRequest.newBuilder(URI.create("http://customer/mcp"));
        McpTransportContext contextWithBlankToken = McpTransportContext.create(
                Map.of(McpUserTokenContext.ACCESS_TOKEN_CONTEXT_KEY, " "));

        assertThatThrownBy(() -> customizer.customize(
                request, "POST", URI.create("http://customer/mcp"), null, contextWithBlankToken))
                .isInstanceOf(IllegalStateException.class);
    }

    private McpSyncHttpClientRequestCustomizer requestCustomizer(
            OAuth2AuthorizedClientManager authorizedClientManager) {
        return this.configuration.userTokenMcpRequestCustomizer(this.tokenContext, authorizedClientManager);
    }

    private McpTransportContext tokenContext(String token) {
        return this.tokenContext.withAccessToken(token, this.tokenContext::transportContext);
    }

    private static OAuth2AuthorizedClient authorizedClient(String tokenValue) {
        var registration = ClientRegistration.withRegistrationId("chatboot-service")
                .clientId("test-client")
                .clientAuthenticationMethod(ClientAuthenticationMethod.NONE)
                .authorizationGrantType(AuthorizationGrantType.CLIENT_CREDENTIALS)
                .tokenUri("http://localhost/token")
                .build();
        Instant issuedAt = Instant.now();
        var token = new OAuth2AccessToken(
                OAuth2AccessToken.TokenType.BEARER,
                tokenValue,
                issuedAt,
                issuedAt.plusSeconds(60));
        return new OAuth2AuthorizedClient(registration, "chatboot-service", token);
    }
}
