package com.bank.accountservice.infrastructure.out.client;

import com.bank.accountservice.application.ports.inbound.AccountUseCase;
import com.bank.accountservice.domain.model.Account;
import com.bank.accountservice.domain.model.AccountId;
import com.bank.accountservice.domain.model.AccountStatus;
import com.bank.accountservice.domain.model.AccountType;
import com.bank.accountservice.infrastructure.in.rest.AccountController;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.cache.CacheManager;
import org.springframework.cache.concurrent.ConcurrentMapCacheManager;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.test.web.servlet.assertj.MockMvcTester;

import java.math.BigDecimal;
import java.util.UUID;

import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@WebMvcTest(
        controllers = AccountController.class,
        properties = "customer-service.url=http://localhost:8080"
)
@Import(AccountControllerTest.CacheTestConfiguration.class)
class AccountControllerTest {

    @TestConfiguration(proxyBeanMethods = false)
    static class CacheTestConfiguration {

        @Bean
        CacheManager cacheManager() {
            return new ConcurrentMapCacheManager();
        }
    }

    @Autowired
    private MockMvcTester mockMvc;

    @MockitoBean
    private AccountUseCase accountUseCase;

    @Test
    void get_shouldReturnAccountAsJson() {
        // given
        UUID id = UUID.randomUUID();
        AccountId accountId = AccountId.of(id);

        Account account = Account.reconstitute(
                accountId,
                UUID.randomUUID(),
                "ACC1234567890",
                AccountType.CHECKING,
                new BigDecimal("100.00"),
                AccountStatus.ACTIVE
        );
        when(accountUseCase.getAccount(accountId)).thenReturn(account);

        // when / then
        mockMvc.get()
                .uri("/api/v1/accounts/{id}", id)
                .accept(MediaType.APPLICATION_JSON)
                .assertThat()
                .hasStatusOk()
                .bodyJson()
                .isLenientlyEqualTo("""
                        {
                          "id": "%s",
                          "accountNumber": "ACC1234567890",
                          "accountType": "CHECKING",
                          "balance": 100.00,
                          "status": "ACTIVE"
                        }
                        """.formatted(id));

        verify(accountUseCase).getAccount(accountId);
    }
}
