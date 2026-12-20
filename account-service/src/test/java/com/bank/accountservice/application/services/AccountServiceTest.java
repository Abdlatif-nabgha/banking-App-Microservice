package com.bank.accountservice.application.services;

import com.bank.accountservice.application.ports.outbound.AccountEventPublisherPort;
import com.bank.accountservice.application.ports.outbound.AccountRepositoryPort;
import com.bank.accountservice.application.ports.outbound.CustomerVerificationPort;
import com.bank.accountservice.domain.model.Account;
import com.bank.accountservice.domain.model.AccountId;
import com.bank.accountservice.domain.model.AccountStatus;
import com.bank.accountservice.domain.model.AccountType;
import com.bank.accountservice.infrastructure.in.rest.AccountController;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;

import java.math.BigDecimal;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.AssertionsForClassTypes.assertThat;
import static org.mockito.Mockito.*;

@WebMvcTest(controllers = AccountController.class)
public class AccountServiceTest {

    @Mock
    private AccountRepositoryPort accountRepositoryPort;

    @Mock
    private CustomerVerificationPort customerVerificationPort;

    @Mock
    private AccountEventPublisherPort accountEventPublisherPort;

    @InjectMocks
    private AccountService accountService;

    @Test
    void deposit_shouldIncreaseBalanceAndSaveAccount() {
        // given
        AccountId accountId = AccountId.generate();
        Account account = Account.reconstitute(
                accountId,
                UUID.randomUUID(),
                "ACC1234567890",
                AccountType.CHECKING,
                new BigDecimal("100.00"),
                AccountStatus.ACTIVE
        );

        when(accountRepositoryPort.findByAccountId(accountId))
                .thenReturn(Optional.of(account));
        when(accountRepositoryPort.save(account))
                .thenReturn(account);

        // when
        Account result = accountService.deposit(accountId, new BigDecimal("50.00"));

        // then
        assertThat(result.getBalance()).isEqualByComparingTo("150.00");

        ArgumentCaptor<Account> savedAccount = ArgumentCaptor.forClass(Account.class);
        verify(accountRepositoryPort).save(savedAccount.capture());
        assertThat(savedAccount.getValue().getBalance())
                .isEqualByComparingTo("150.00");

        verify(accountRepositoryPort).findByAccountId(accountId);
        verifyNoInteractions(customerVerificationPort, accountEventPublisherPort);
    }
}
