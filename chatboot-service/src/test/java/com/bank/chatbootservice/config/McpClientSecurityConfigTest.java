package com.bank.chatbootservice.config;

import com.bank.chatbootservice.security.McpUserTokenContext;
import io.modelcontextprotocol.client.transport.customizer.McpSyncHttpClientRequestCustomizer;
import io.modelcontextprotocol.common.McpTransportContext;
import org.junit.jupiter.api.Test;

import java.net.URI;
import java.net.http.HttpRequest;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class McpClientSecurityConfigTest {

    private final McpClientSecurityConfig configuration = new McpClientSecurityConfig();

    @Test
    void requestCustomizerUsesTheTokenFromEachRequestContext() {
        McpSyncHttpClientRequestCustomizer customizer = this.configuration.userTokenMcpRequestCustomizer();
        HttpRequest.Builder firstRequest = HttpRequest.newBuilder(URI.create("http://customer/mcp"));
        HttpRequest.Builder secondRequest = HttpRequest.newBuilder(URI.create("http://account/mcp"));

        customizer.customize(firstRequest, "POST", URI.create("http://customer/mcp"), null,
                tokenContext("employee-token-one"));
        customizer.customize(secondRequest, "POST", URI.create("http://account/mcp"), null,
                tokenContext("employee-token-two"));

        assertThat(firstRequest.build().headers().firstValue("Authorization"))
                .contains("Bearer employee-token-one");
        assertThat(secondRequest.build().headers().firstValue("Authorization"))
                .contains("Bearer employee-token-two");
    }

    @Test
    void requestCustomizerRejectsRequestsWithoutAUserToken() {
        McpSyncHttpClientRequestCustomizer customizer = this.configuration.userTokenMcpRequestCustomizer();
        HttpRequest.Builder request = HttpRequest.newBuilder(URI.create("http://customer/mcp"));

        assertThatThrownBy(() -> customizer.customize(
                request, "POST", URI.create("http://customer/mcp"), null, McpTransportContext.EMPTY))
                .isInstanceOf(IllegalStateException.class);
    }

    private static McpTransportContext tokenContext(String token) {
        return McpTransportContext.create(Map.of(McpUserTokenContext.ACCESS_TOKEN_CONTEXT_KEY, token));
    }
}
