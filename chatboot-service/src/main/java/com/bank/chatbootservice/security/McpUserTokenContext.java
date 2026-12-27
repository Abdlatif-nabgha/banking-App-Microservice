package com.bank.chatbootservice.security;

import io.modelcontextprotocol.common.McpTransportContext;
import org.springframework.stereotype.Component;
import org.springframework.util.Assert;
import org.springframework.util.StringUtils;

import java.util.Map;
import java.util.function.Supplier;

@Component
public class McpUserTokenContext {

    public static final String ACCESS_TOKEN_CONTEXT_KEY = "chatboot.user-access-token";

    private final ThreadLocal<String> accessToken = new ThreadLocal<>();

    public <T> T withAccessToken(String token, Supplier<T> operation) {
        Assert.hasText(token, "User access token must not be empty");
        Assert.notNull(operation, "Operation must not be null");

        String previousToken = this.accessToken.get();
        this.accessToken.set(token);
        try {
            return operation.get();
        }
        finally {
            if (previousToken == null) {
                this.accessToken.remove();
            }
            else {
                this.accessToken.set(previousToken);
            }
        }
    }

    public McpTransportContext transportContext() {
        String token = this.accessToken.get();
        return token == null ? McpTransportContext.EMPTY
                : McpTransportContext.create(Map.of(ACCESS_TOKEN_CONTEXT_KEY, token));
    }

    public boolean containsAccessToken(McpTransportContext context) {
        return context.get(ACCESS_TOKEN_CONTEXT_KEY) != null;
    }

    public String accessToken(McpTransportContext context) {
        Object token = context.get(ACCESS_TOKEN_CONTEXT_KEY);
        if (!(token instanceof String accessToken) || !StringUtils.hasText(accessToken)) {
            throw new IllegalStateException("Authenticated employee token is invalid");
        }
        return accessToken;
    }
}
