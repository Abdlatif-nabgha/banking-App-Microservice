package com.bank.customerservice.infrastructure.config;

import org.junit.jupiter.api.Test;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.oauth2.jwt.Jwt;

import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

class KeycloakRoleMappingTest {

    @Test
    void mapsKnownRealmRolesAndKeepsScopeAuthorities() {
        Jwt jwt = Jwt.withTokenValue("test-token")
                .header("alg", "none")
                .claim("scope", "openid profile")
                .claim("realm_access", Map.of("roles", List.of(
                        "BANKING_ADMIN",
                        "BANKING_TELLER",
                        "BANKING_AUDITOR",
                        "OTHER_ROLE")))
                .build();

        var authentication = new SecurityConfig().jwtAuthenticationConverter().convert(jwt);

        assertThat(authentication.getAuthorities())
                .extracting(GrantedAuthority::getAuthority)
                .contains(
                        "ROLE_BANKING_ADMIN",
                        "ROLE_BANKING_TELLER",
                        "ROLE_BANKING_AUDITOR",
                        "SCOPE_openid",
                        "SCOPE_profile")
                .doesNotContain("ROLE_OTHER_ROLE");
    }

    @Test
    void missingRealmRolesDoesNotRemoveScopeAuthorities() {
        Jwt jwt = Jwt.withTokenValue("test-token")
                .header("alg", "none")
                .claim("scope", "customers.read")
                .build();

        var authentication = new SecurityConfig().jwtAuthenticationConverter().convert(jwt);

        assertThat(authentication.getAuthorities())
                .extracting(GrantedAuthority::getAuthority)
                .contains("SCOPE_customers.read", "FACTOR_BEARER");
    }

    @Test
    void chatbotServiceTokenDoesNotReceiveEmployeeRoleAuthorities() {
        Jwt jwt = Jwt.withTokenValue("service-token")
                .header("alg", "none")
                .claim("azp", "banking-chatboot-service")
                .claim("realm_access", Map.of("roles", List.of("BANKING_ADMIN")))
                .build();

        var authentication = new SecurityConfig().jwtAuthenticationConverter().convert(jwt);

        assertThat(authentication.getAuthorities())
                .extracting(GrantedAuthority::getAuthority)
                .doesNotContain("ROLE_BANKING_ADMIN");
    }
}
