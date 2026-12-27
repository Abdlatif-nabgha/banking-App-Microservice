package com.bank.customerservice.application.services;

import com.bank.customerservice.application.ports.inbound.CustomerUseCase;
import com.bank.customerservice.application.ports.outbound.CustomerRepositoryPort;
import com.bank.customerservice.domain.model.Customer;
import com.bank.customerservice.domain.model.CustomerId;
import com.bank.customerservice.infrastructure.in.mcp.CustomerMcpAdapter;
import com.bank.customerservice.infrastructure.in.rest.CustomerController;
import com.bank.customerservice.infrastructure.in.rest.dto.CustomerPatchRequest;
import com.bank.customerservice.infrastructure.in.rest.dto.CustomerRequest;
import com.bank.customerservice.infrastructure.in.rest.dto.CustomerUpdateRequest;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.config.annotation.method.configuration.EnableMethodSecurity;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.test.context.junit.jupiter.SpringJUnitConfig;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@SpringJUnitConfig(CustomerAuthorizationTest.TestConfig.class)
class CustomerAuthorizationTest {

    private static final UUID CUSTOMER_UUID = UUID.fromString("6f5038ad-4110-4d8c-bcc3-33db0ecbf16f");
    private static final CustomerId CUSTOMER_ID = CustomerId.of(CUSTOMER_UUID);

    @Autowired
    private CustomerUseCase customerUseCase;
    @Autowired
    private CustomerController customerController;
    @Autowired
    private CustomerMcpAdapter customerMcpAdapter;
    @Autowired
    private InMemoryCustomerRepository repository;

    @BeforeEach
    void setUp() {
        this.repository.reset();
    }

    @AfterEach
    void clearSecurityContext() {
        SecurityContextHolder.clearContext();
    }

    @Test
    void tellerCanUseRestReadCreateAndUpdateButCannotDelete() {
        authenticate("BANKING_TELLER");

        assertRestReadsAllowed();
        assertThatCode(() -> this.customerController.createCustomer(customerRequest()))
                .doesNotThrowAnyException();
        assertThatCode(() -> this.customerController.update(
                CUSTOMER_UUID, new CustomerUpdateRequest("Updated", "Name", "555-0101")))
                .doesNotThrowAnyException();
        assertThatCode(() -> this.customerController.patch(
                CUSTOMER_UUID, new CustomerPatchRequest("Patched", null, null)))
                .doesNotThrowAnyException();
        assertDenied(() -> this.customerController.delete(CUSTOMER_UUID));
    }

    @Test
    void auditorCanReadThroughRestButCannotMutate() {
        authenticate("BANKING_AUDITOR");

        assertRestReadsAllowed();
        assertDenied(() -> this.customerController.createCustomer(customerRequest()));
        assertDenied(() -> this.customerController.update(
                CUSTOMER_UUID, new CustomerUpdateRequest("Updated", "Name", "555-0101")));
        assertDenied(() -> this.customerController.patch(
                CUSTOMER_UUID, new CustomerPatchRequest("Patched", null, null)));
        assertDenied(() -> this.customerController.delete(CUSTOMER_UUID));
    }

    @Test
    void adminCanUseAllRestOperations() {
        authenticate("BANKING_ADMIN");

        assertRestReadsAllowed();
        assertThatCode(() -> this.customerController.createCustomer(customerRequest()))
                .doesNotThrowAnyException();
        assertThatCode(() -> this.customerController.update(
                CUSTOMER_UUID, new CustomerUpdateRequest("Updated", "Name", "555-0101")))
                .doesNotThrowAnyException();
        assertThatCode(() -> this.customerController.patch(
                CUSTOMER_UUID, new CustomerPatchRequest("Patched", null, null)))
                .doesNotThrowAnyException();
        assertThatCode(() -> this.customerController.delete(CUSTOMER_UUID))
                .doesNotThrowAnyException();
    }

    @Test
    void tellerCanReadAndCreateThroughMcpButCannotDelete() {
        authenticate("BANKING_TELLER");

        assertThatCode(() -> this.customerMcpAdapter.getAllCustomers()).doesNotThrowAnyException();
        assertThatCode(() -> this.customerMcpAdapter.getCustomerById(CUSTOMER_UUID))
                .doesNotThrowAnyException();
        assertThatCode(() -> this.customerMcpAdapter.createCustomer(customerRequest()))
                .doesNotThrowAnyException();
        assertDenied(() -> this.customerMcpAdapter.deleteCustomer(CUSTOMER_UUID));
    }

    @Test
    void auditorCanReadThroughMcpButCannotCreateOrDelete() {
        authenticate("BANKING_AUDITOR");

        assertThatCode(() -> this.customerMcpAdapter.getAllCustomers()).doesNotThrowAnyException();
        assertThatCode(() -> this.customerMcpAdapter.getCustomerById(CUSTOMER_UUID))
                .doesNotThrowAnyException();
        assertDenied(() -> this.customerMcpAdapter.createCustomer(customerRequest()));
        assertDenied(() -> this.customerMcpAdapter.deleteCustomer(CUSTOMER_UUID));
    }

    @Test
    void adminCanUseAllMcpOperations() {
        authenticate("BANKING_ADMIN");

        assertThatCode(() -> this.customerMcpAdapter.getAllCustomers()).doesNotThrowAnyException();
        assertThatCode(() -> this.customerMcpAdapter.getCustomerById(CUSTOMER_UUID))
                .doesNotThrowAnyException();
        assertThatCode(() -> this.customerMcpAdapter.createCustomer(customerRequest()))
                .doesNotThrowAnyException();
        assertThatCode(() -> this.customerMcpAdapter.deleteCustomer(CUSTOMER_UUID))
                .doesNotThrowAnyException();
    }

    private void assertRestReadsAllowed() {
        assertThatCode(() -> this.customerController.getAllCustomers()).doesNotThrowAnyException();
        assertThatCode(() -> this.customerController.getCustomerById(CUSTOMER_UUID))
                .doesNotThrowAnyException();
        assertThatCode(() -> this.customerUseCase.findAll()).doesNotThrowAnyException();
        assertThatCode(() -> this.customerUseCase.findById(CUSTOMER_ID)).doesNotThrowAnyException();
    }

    private static CustomerRequest customerRequest() {
        return new CustomerRequest("Teller", "Tester", "teller@example.com", "555-0100");
    }

    private static void authenticate(String role) {
        var authentication = new UsernamePasswordAuthenticationToken(
                "employee",
                "not-used",
                List.of(new SimpleGrantedAuthority("ROLE_" + role)));
        var context = SecurityContextHolder.createEmptyContext();
        context.setAuthentication(authentication);
        SecurityContextHolder.setContext(context);
    }

    private static void assertDenied(org.assertj.core.api.ThrowableAssert.ThrowingCallable operation) {
        assertThatThrownBy(operation).isInstanceOf(AccessDeniedException.class);
    }

    @Configuration(proxyBeanMethods = false)
    @EnableMethodSecurity
    static class TestConfig {

        @Bean
        InMemoryCustomerRepository customerRepositoryPort() {
            return new InMemoryCustomerRepository();
        }

        @Bean
        CustomerUseCase customerUseCase(CustomerRepositoryPort customerRepositoryPort) {
            return new CustomerService(customerRepositoryPort);
        }

        @Bean
        CustomerController customerController(CustomerUseCase customerUseCase) {
            return new CustomerController(customerUseCase);
        }

        @Bean
        CustomerMcpAdapter customerMcpAdapter(CustomerUseCase customerUseCase) {
            return new CustomerMcpAdapter(customerUseCase);
        }
    }

    static class InMemoryCustomerRepository implements CustomerRepositoryPort {

        private final List<Customer> customers = new ArrayList<>();

        void reset() {
            this.customers.clear();
            this.customers.add(new Customer(CUSTOMER_ID, "Existing", "Customer", "existing@example.com", null));
        }

        @Override
        public List<Customer> findAll() {
            return List.copyOf(this.customers);
        }

        @Override
        public Optional<Customer> findById(CustomerId id) {
            return this.customers.stream().filter(customer -> customer.id().equals(id)).findFirst();
        }

        @Override
        public Customer save(Customer customer) {
            this.customers.removeIf(existing -> existing.id().equals(customer.id()));
            this.customers.add(customer);
            return customer;
        }

        @Override
        public void deleteById(CustomerId id) {
            this.customers.removeIf(customer -> customer.id().equals(id));
        }
    }
}
