package com.bank.transactionservice.infrastructure.config;


import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.authority.AuthorityUtils;
import org.springframework.security.oauth2.client.OAuth2AuthorizedClientManager;
import org.springframework.security.oauth2.client.OAuth2AuthorizedClientService;
import org.springframework.security.oauth2.client.web.client.OAuth2ClientHttpRequestInterceptor;
import org.springframework.web.client.RestClient;

@Configuration
public class RestClientConfig {

    @Bean
    RestClient accountRestClient(
            @Value("${account-service.url}") String baseUrl,
            OAuth2AuthorizedClientManager authorizedClientManager,
            OAuth2AuthorizedClientService authorizedClientService) {
        var oauth2Interceptor = new OAuth2ClientHttpRequestInterceptor(authorizedClientManager);
        oauth2Interceptor.setClientRegistrationIdResolver(request -> "account-service");
        oauth2Interceptor.setPrincipalResolver(request -> transactionServicePrincipal());
        oauth2Interceptor.setAuthorizationFailureHandler(
                OAuth2ClientHttpRequestInterceptor.authorizationFailureHandler(authorizedClientService));

        return RestClient.builder()
                .baseUrl(baseUrl)
                .requestInterceptor(oauth2Interceptor)
                .build();
    }

    private static Authentication transactionServicePrincipal() {
        return UsernamePasswordAuthenticationToken.authenticated(
                "transaction-service", null, AuthorityUtils.NO_AUTHORITIES);
    }
}
