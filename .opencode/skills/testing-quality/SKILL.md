---
name: testing-quality
description: >-
  Plan, write, review and run tests for the Banking App microservices. Use when adding or
  changing domain logic, use cases, REST controllers, persistence adapters, Kafka events,
  OAuth2 security, MCP tools or circuit breakers, and when establishing quality gates,
  test strategy or coverage checks. Requires an audit and approved plan before modifying code.
---

# Testing and Quality

## Purpose

Keep the existing hexagonal boundaries verified by fast unit tests, adapter slice tests,
integration tests and security tests. Tests must be deterministic, meaningful, and must
not weaken security or require production secrets.

Gate: before adding/changing application code or test dependencies for a significant task,
audit the current tests and gaps, present a plan and **wait for explicit approval**. This
skill can be used read-only for review/audit at any time.

## Actual test setup

- JUnit 5 + Mockito + AssertJ; Spring Boot test slices use Boot 4 package names:
  `@WebMvcTest` from `org.springframework.boot.webmvc.test.autoconfigure`,
  `@DataJpaTest` from `org.springframework.boot.data.jpa.test.autoconfigure`,
  `@MockitoBean`, `MockMvcTester` (see `account-service` controller tests).
- Test dependencies are per-module in `<module>/pom.xml` (Boot starter `*-test` artifacts:
  `webmvc-test`, `data-jpa-test`, `actuator-test`, `flyway-test`, `kafka-test`, `mail-test`,
  `thymeleaf-test`, `mockito-core`, `reactor-test`). There is no H2/Testcontainers/Jacoco/
  Checkstyle/Spotless/ArchUnit configured at the parent or module level.
- `account-service/.../pom.xml` configures `maven-surefire-plugin` with a Mockito
  `-javaagent` pointing at the local Maven repository; keep that working.
- **Integration tests use the real local PostgreSQL from `docker-compose.yaml`**:
  `account-service/.../AccountRepositoryIntegrationTest` sets
  `@AutoConfigureTestDatabase(replace = NONE)` and datasource `jdbc:postgresql://localhost:5433/accountdb`
  with local dev credentials, and `@DataJpaTest(properties = ...)`. `customer-service`
  `@DataJpaTest` tests also expect a running DB/config. Do not assume tests are self-contained
  without infra; check before running.

### Current coverage map (verify before relying on it)

| Module | Existing tests | Notable gaps |
| :--- | :--- | :--- |
| `customer-service` | `CustomerServiceTest` (Mockito), `CustomerAuthorizationTest` (role matrix via Spring Security test support and in-memory repo, REST + MCP service methods), `KeycloakRoleMappingTest` (role/scope converter, chatbot service token exclusion), persistence `@DataJpaTest` integration tests, context load | Controller-level MockMvc auth tests, MCP endpoint HTTP-level tests, 401/403 over HTTP, validation/error mapping |
| `account-service` | `AccountServiceTest` (currently `@WebMvcTest` style with mocked use case, domain/use-case behavior), `AccountControllerTest` (`@WebMvcTest`, `MockMvcTester`), `AccountRepositoryIntegrationTest` (`@DataJpaTest`, real Postgres), context load | Idempotency aspect tests, Kafka publisher tests, circuit breaker/fallback tests, security tests, JWT/401 tests |
| `transaction-service` | `TransactionServiceTest` (nested deposit/withdraw/transfer incl. compensation and failure), `RestClientConfigTest` (client-credentials bearer token against stub HTTP server), context load | Controller MockMvc tests, security/RBAC tests, OAuth2 client config lifecycle, Kafka/event tests (service currently no Kafka producer) |
| `chatboot-service` | `EbankAIAgentTest` (conversation ID scoping, subject required), `McpClientSecurityConfigTest` (user token precedence, service fallback, failure on malformed token), `McpUserTokenContextTest` (nested scope, thread isolation), context load | Controller auth/401, MCP client integration with stub server, advisor reasoning-strip behavior |
| `gateway-service` | `GatewayServiceApplicationTests` (context load with explicit issuer/jwk-set/audiences properties) | Route tests, 401 vs public docs/health, JWT converter/audience behavior, downstream propagation |
| `notification-service` | Context load only | Kafka listener test (embedded Kafka or mocked listener), email rendering/sender tests, deduplication/idempotency if introduced |
| `config-service` | Context load only | Config serving test (avoid calling remote GitHub blindly), error behavior |
| `discovery-service` | Context load only | Minimal; avoid overengineering |

## Testing principles for this repo

1. **Domain/application first**: pure domain model invariants and application services
   with Mockito on outbound ports; no Spring context needed for these.
2. **Match module conventions**: `application/service` in transaction vs
   `application/services` in account/customer; test packages mirror main packages.
3. **Adapter slices**:
   - REST: `@WebMvcTest(controllers = X.class)` with `@MockitoBean` for use cases,
     `MockMvcTester` or MockMvc. For secured endpoints, import/provide the real
     `SecurityConfig` and use `@WithMockUser`/`jwt()` post-processors, or test security
     separately; never disable security globally.
   - Persistence: `@DataJpaTest` + `@Import(Adapter.class)`; prefer existing Postgres setup
     unless a test plan (approved) proposes Testcontainers. Keep tests transactional/clean;
     do not depend on execution order.
   - Messaging: account `spring-kafka-test` and notification `spring-kafka-test` are
     available. Prefer an embedded Kafka or mocked `KafkaTemplate`/listener; avoid relying
     on developer's local broker for unit-level tests. Isolate topics/groups per test.
   - Clients: use a local stub HTTP server like `RestClientConfigTest`; never call real
     Keycloak/other services in tests.
4. **Security tests** (see `security-hardening` skill): 401 without JWT, 403 wrong role,
   2xx allowed role, machine token vs employee token behavior, wrong audience/issuer,
   MCP authorization. Mock JWT claims (`realm_access.roles`, `azp`, `aud`) explicitly.
5. **Business-critical scenarios to preserve/extend**:
   - Account invariants: insufficient funds, zero-balance close, status transitions,
     deposits/withdrawals.
   - `@Idempotent`: repeated key + same body replays stored response; different body → 422;
     PENDING → 409; failed call removes key; no key executes normally.
   - Transaction saga: destination failure triggers source compensation; compensation
     failure recorded/handled; insufficient balance rejected; account service unavailable
     maps to circuit breaker fallback behavior.
   - Customer RBAC matrix for REST and MCP (existing `CustomerAuthorizationTest`).
   - Kafka `AccountOpenedEvent` serialization/deserialization and notification handling.
   - Chatbot: JWT subject-scoped conversation memory and user token precedence over service
     credentials; never fall back when a malformed user token is present.
6. **Quality without overengineering**:
   - Do not add libraries (Testcontainers, ArchUnit, Jacoco, etc.) unless the approved plan
     justifies them and the user approves the dependency change.
   - Do not chase coverage percentages; assert behavior and edge cases.
   - Follow existing naming style per module (`should...`/`..._should...`).
   - Avoid flaky timing/sleeps; use deterministic mocks, latches with timeouts, or Awaitility
     only if already available/approved.
   - Tests must not contain real secrets/tokens; use dummy values and env placeholders.
   - Test code is production-quality: clear arrange/act/assert, no dead tests, no ignored
     failures, no `Thread.sleep` polling loops unless unavoidable.

## Workflow

1. **Audit**: list tests per module, how they run, infra dependencies, and concrete gaps
   relevant to the task. Note if Docker infra must be running.
2. **Plan**: specify new/changed test classes, what each proves, whether any dependency
   change is needed, and commands to run. **Wait for approval.**
3. **Implement** tests alongside the smallest code change (if code changes were approved);
   keep existing tests passing.
4. **Run** targeted tests first, then module tests, then `mvn clean verify` if feasible.
   Report exact commands and results; do not hide failures or skip tests silently.
5. **Review quality**: assertions not just mocks, negative cases, security cases, no
   duplicated test setup, no unnecessary dependencies.

## Commands

```bash
# List tests
find . -path '*/src/test/java/*' -name '*.java' | sort

# Full build (needs Docker infra for DB-backed tests: docker compose up -d)
mvn clean verify

# One module (also builds required reactor modules)
mvn -pl account-service -am test

# Single test class
mvn -pl transaction-service test -Dtest=TransactionServiceTest

# Skip tests when only checking compilation (do not present as validation)
mvn -q -DskipTests package
```

If infrastructure is not running, state that DB-backed tests could not be executed; never
report them as passing. Do not start/modify Docker services or databases without approval
when it changes environment state; a read-only test run that requires existing local infra
should be confirmed if uncertain.
