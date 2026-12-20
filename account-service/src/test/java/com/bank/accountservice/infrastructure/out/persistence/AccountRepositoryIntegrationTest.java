package com.bank.accountservice.infrastructure.out.persistence;

import com.bank.accountservice.application.ports.outbound.AccountRepositoryPort;
import com.bank.accountservice.domain.model.Account;
import com.bank.accountservice.domain.model.AccountStatus;
import com.bank.accountservice.domain.model.AccountType;
import jakarta.persistence.EntityManager;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.boot.jdbc.test.autoconfigure.AutoConfigureTestDatabase;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.cache.CacheManager;
import org.springframework.cache.concurrent.ConcurrentMapCacheManager;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;

import java.math.BigDecimal;
import java.util.UUID;

import static org.assertj.core.api.AssertionsForClassTypes.assertThat;


@DataJpaTest(properties = {
        "customer-service.url=http://localhost:8080",
        "spring.datasource.url=jdbc:postgresql://localhost:5433/accountdb",
        "spring.datasource.username=account_user",
        "spring.datasource.password=account_password",
        "spring.flyway.enabled=true"
})
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Import({AccountPersistenceAdapter.class, AccountRepositoryIntegrationTest.CacheTestConfiguration.class})
public class AccountRepositoryIntegrationTest {

    @TestConfiguration(proxyBeanMethods = false)
    static class CacheTestConfiguration {

        @Bean
        CacheManager cacheManager() {
            return new ConcurrentMapCacheManager();
        }
    }

    @Autowired
    private AccountRepositoryPort accountRepositoryPort;

    @Autowired
    private EntityManager entityManager;

    @Test
    void save_shouldPersistAndRetrieveAccount() {
        // given
        Account account = Account.open(
                UUID.randomUUID(),
                "ACC1234567890",
                AccountType.SAVINGS
        );

        account.deposit(new BigDecimal("250.00"));

        // when
        Account saved = accountRepositoryPort.save(account);

        // Ensures the next query really reads from the database.
        entityManager.flush();
        entityManager.clear();

        Account found = accountRepositoryPort.findByAccountId(saved.getId())
                .orElseThrow();

        // then
        assertThat(found.getId()).isEqualTo(saved.getId());
        assertThat(found.getAccountNumber()).isEqualTo("ACC1234567890");
        assertThat(found.getBalance()).isEqualByComparingTo("250.00");
        assertThat(found.getStatus()).isEqualTo(AccountStatus.ACTIVE);
    }

}
