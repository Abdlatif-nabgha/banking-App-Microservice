package com.bank.accountservice.infrastructure.out.client;


import com.bank.accountservice.application.ports.outbound.CustomerInfo;
import com.bank.accountservice.application.ports.outbound.CustomerVerificationPort;
import com.bank.accountservice.domain.exception.CustomerServiceUnavailableException;
import io.github.resilience4j.circuitbreaker.annotation.CircuitBreaker;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.RestClient;

import java.util.Optional;
import java.util.UUID;

@Component
@RequiredArgsConstructor
@Slf4j
public class CustomerRestAdapter implements CustomerVerificationPort {

    private final RestClient customerServiceRestClient;

    @Override
    @CircuitBreaker(name = "customer-service", fallbackMethod = "findCustomerFallback")
    public Optional<CustomerInfo> findCustomer(UUID customerId) {
        try {
            CustomerClientResponse response = customerServiceRestClient.get()
                    .uri("/api/v1/customers/{id}", customerId)
                    .retrieve()
                    .body(CustomerClientResponse.class);
            return Optional.of(new CustomerInfo(response.id(), response.firstName(), response.lastName(), response.email()));
        } catch (HttpClientErrorException.NotFound e) {
            return Optional.empty();
        }
    }

    private Optional<CustomerInfo> findCustomerFallback(UUID customerId, Throwable ex) {
        log.warn("customer-service unavailable ({}): {}", ex.getClass().getSimpleName(), ex.getMessage());
        throw new CustomerServiceUnavailableException();
    }
}
