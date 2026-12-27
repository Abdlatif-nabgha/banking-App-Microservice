package com.bank.transactionservice.infrastructure.config;

import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.security.oauth2.client.OAuth2AuthorizedClient;
import org.springframework.security.oauth2.client.OAuth2AuthorizedClientManager;
import org.springframework.security.oauth2.client.OAuth2AuthorizedClientService;
import org.springframework.security.oauth2.client.OAuth2AuthorizeRequest;
import org.springframework.security.oauth2.client.registration.ClientRegistration;
import org.springframework.security.oauth2.core.AuthorizationGrantType;
import org.springframework.security.oauth2.core.ClientAuthenticationMethod;
import org.springframework.security.oauth2.core.OAuth2AccessToken;
import org.springframework.web.client.RestClient;

import java.io.IOException;
import java.math.BigDecimal;
import java.net.InetSocketAddress;
import java.time.Instant;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class RestClientConfigTest {

    private HttpServer server;

    @AfterEach
    void stopServer() {
        if (server != null) {
            server.stop(0);
        }
    }

    @Test
    void accountRestClientAddsTheClientCredentialsBearerToken() throws IOException {
        var authorizationHeader = new AtomicReference<String>();
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/api/v1/accounts/", exchange -> {
            authorizationHeader.set(exchange.getRequestHeaders().getFirst("Authorization"));
            exchange.getRequestBody().readAllBytes();
            exchange.sendResponseHeaders(204, -1);
            exchange.close();
        });
        server.start();

        var authorizedClientManager = mock(OAuth2AuthorizedClientManager.class);
        var authorizedClientService = mock(OAuth2AuthorizedClientService.class);
        var registration = ClientRegistration.withRegistrationId("account-service")
                .clientId("banking-transaction-service")
                .clientSecret("test-secret")
                .clientAuthenticationMethod(ClientAuthenticationMethod.CLIENT_SECRET_BASIC)
                .authorizationGrantType(AuthorizationGrantType.CLIENT_CREDENTIALS)
                .tokenUri("http://localhost/token")
                .build();
        var issuedAt = Instant.now();
        var token = new OAuth2AccessToken(
                OAuth2AccessToken.TokenType.BEARER,
                "test-access-token",
                issuedAt,
                issuedAt.plusSeconds(300));
        when(authorizedClientManager.authorize(any(OAuth2AuthorizeRequest.class)))
                .thenReturn(new OAuth2AuthorizedClient(registration, "transaction-service", token));

        RestClient accountRestClient = new RestClientConfig().accountRestClient(
                "http://127.0.0.1:" + server.getAddress().getPort(),
                authorizedClientManager,
                authorizedClientService);

        accountRestClient.post()
                .uri("/api/v1/accounts/{id}/deposit", UUID.randomUUID())
                .body(Map.of("amount", new BigDecimal("1.00")))
                .retrieve()
                .toBodilessEntity();

        assertThat(authorizationHeader.get()).isEqualTo("Bearer test-access-token");
        var authorizeRequest = org.mockito.ArgumentCaptor.forClass(OAuth2AuthorizeRequest.class);
        verify(authorizedClientManager).authorize(authorizeRequest.capture());
        assertThat(authorizeRequest.getValue().getClientRegistrationId()).isEqualTo("account-service");
        assertThat(authorizeRequest.getValue().getPrincipal().getName()).isEqualTo("transaction-service");
    }
}
