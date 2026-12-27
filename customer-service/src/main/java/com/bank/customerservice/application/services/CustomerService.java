package com.bank.customerservice.application.services;

import com.bank.customerservice.application.ports.inbound.CustomerUseCase;
import com.bank.customerservice.application.ports.outbound.CustomerRepositoryPort;
import com.bank.customerservice.domain.model.Customer;
import com.bank.customerservice.domain.exception.CustomerNotFoundException;
import com.bank.customerservice.domain.model.CustomerId;
import org.springframework.security.access.prepost.PreAuthorize;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

@Service
@Transactional(readOnly = true)
@RequiredArgsConstructor
public class CustomerService implements CustomerUseCase {

    private final CustomerRepositoryPort customers;

    @Override
    @PreAuthorize("hasAnyRole('BANKING_ADMIN', 'BANKING_TELLER', 'BANKING_AUDITOR')")
    public List<Customer> findAll() {
        return customers.findAll();
    }

    @Override
    @PreAuthorize("hasAnyRole('BANKING_ADMIN', 'BANKING_TELLER', 'BANKING_AUDITOR')")
    public Customer findById(CustomerId id) {
        return customers.findById(id)
                .orElseThrow(() -> new CustomerNotFoundException(id));
    }

    @Override
    @PreAuthorize("hasAnyRole('BANKING_ADMIN', 'BANKING_TELLER')")
    @Transactional
    public Customer create(CustomerDetails d) {
        return customers.save(
                new Customer(CustomerId.generate(), d.firstName(), d.lastName(), d.email(), d.phoneNumber())
        );
    }

    @Override
    @PreAuthorize("hasAnyRole('BANKING_ADMIN', 'BANKING_TELLER')")
    @Transactional
    public Customer update(CustomerId id, CustomerPutDetails d) {
        Customer customer = findById(id);
        return customers.save(customer.withDetails(
                d.firstName(),
                d.lastName(),
                customer.email(),
                d.phoneNumber()
        ));
    }

    @Override
    @PreAuthorize("hasAnyRole('BANKING_ADMIN', 'BANKING_TELLER')")
    @Transactional
    public Customer patch(CustomerId id, CustomerPatchDetails customer) {
        Customer existing = findById(id);
        String updateFirstName = (customer.firstName() != null && !customer.firstName().isBlank())
                ? customer.firstName()
                : existing.firstName();
        String updatedLastName = (customer.lastName() != null && !customer.lastName().isBlank())
                ? customer.lastName()
                : existing.lastName();
        String updatedPhone = (customer.phoneNumber() != null && !customer.phoneNumber().isBlank())
                ? customer.phoneNumber()
                : existing.phoneNumber();
        return customers.save(
                existing.withDetails(updateFirstName, updatedLastName, existing.email(), updatedPhone)
        );
    }

    @Override
    @PreAuthorize("hasRole('BANKING_ADMIN')")
    @Transactional
    public void delete(CustomerId id) {
        customers.deleteById(id);
    }
}
