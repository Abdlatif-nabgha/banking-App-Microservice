package com.bank.chatbootservice.security;

import org.junit.jupiter.api.Test;

import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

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

    @Test
    void accessTokensRemainIsolatedAcrossConcurrentThreads() throws Exception {
        try (var executor = Executors.newFixedThreadPool(2)) {
            var bothRequestsReady = new CountDownLatch(2);
            var releaseRequests = new CountDownLatch(1);
            CompletableFuture<String> tellerToken = CompletableFuture.supplyAsync(
                    () -> readTokenAfterOverlap("teller-token", bothRequestsReady, releaseRequests), executor);
            CompletableFuture<String> auditorToken = CompletableFuture.supplyAsync(
                    () -> readTokenAfterOverlap("auditor-token", bothRequestsReady, releaseRequests), executor);

            try {
                assertThat(bothRequestsReady.await(5, TimeUnit.SECONDS)).isTrue();
            }
            finally {
                releaseRequests.countDown();
            }

            assertThat(tellerToken.get(5, TimeUnit.SECONDS)).isEqualTo("teller-token");
            assertThat(auditorToken.get(5, TimeUnit.SECONDS)).isEqualTo("auditor-token");
        }
    }

    private String readTokenAfterOverlap(
            String token,
            CountDownLatch bothRequestsReady,
            CountDownLatch releaseRequests) {
        return this.context.withAccessToken(token, () -> {
            bothRequestsReady.countDown();
            await(releaseRequests);
            return (String) this.context.transportContext().get(McpUserTokenContext.ACCESS_TOKEN_CONTEXT_KEY);
        });
    }

    private static void await(CountDownLatch latch) {
        try {
            if (!latch.await(5, TimeUnit.SECONDS)) {
                throw new AssertionError("Timed out waiting for concurrent requests");
            }
        }
        catch (InterruptedException exception) {
            Thread.currentThread().interrupt();
            throw new AssertionError("Interrupted while waiting for concurrent requests", exception);
        }
    }
}
