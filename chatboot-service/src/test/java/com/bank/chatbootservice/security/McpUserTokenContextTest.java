package com.bank.chatbootservice.security;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class McpUserTokenContextTest {

    private final McpUserTokenContext context = new McpUserTokenContext();

    @Test
    void accessTokenIsScopedAndRestoredAfterNestedOperations() {
        this.context.withAccessToken("outer-token", () -> {
            assertThat(this.context.transportContext().get(McpUserTokenContext.ACCESS_TOKEN_CONTEXT_KEY))
                    .isEqualTo("outer-token");

            this.context.withAccessToken("inner-token", () ->
                    assertThat(this.context.transportContext().get(McpUserTokenContext.ACCESS_TOKEN_CONTEXT_KEY))
                            .isEqualTo("inner-token"));

            assertThat(this.context.transportContext().get(McpUserTokenContext.ACCESS_TOKEN_CONTEXT_KEY))
                    .isEqualTo("outer-token");
            return null;
        });

        assertThat(this.context.transportContext()).isSameAs(io.modelcontextprotocol.common.McpTransportContext.EMPTY);
    }
}
