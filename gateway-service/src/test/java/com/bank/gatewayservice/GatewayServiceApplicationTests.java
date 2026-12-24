package com.bank.gatewayservice;

import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;

@SpringBootTest(properties = {
        "spring.security.oauth2.resourceserver.jwt.issuer-uri=http://localhost:8180/realms/banking",
        "spring.security.oauth2.resourceserver.jwt.jwk-set-uri=http://localhost:8180/realms/banking/protocol/openid-connect/certs",
        "spring.security.oauth2.resourceserver.jwt.audiences=banking-api"
})
class GatewayServiceApplicationTests {

    @Test
    void contextLoads() {
    }

}
