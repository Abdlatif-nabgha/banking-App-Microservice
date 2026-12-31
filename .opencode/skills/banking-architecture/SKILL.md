---
name: banking-architecture
description: >-
  Understand, audit and extend the Banking App microservices architecture safely.
  Use when adding or changing a domain model, use case, port, adapter, REST endpoint,
  Kafka event, MCP tool, gateway route, service-to-service call, or shared configuration.
  Also use before proposing any structural refactor or evaluating hexagonal/DDD boundaries.
---

# Banking Architecture

## Purpose

Keep changes aligned with the real architecture of this repository: Java 25,
Spring Boot 4.1.1, Spring Cloud 2025.1.2, Spring AI 2.0.1, Maven multi-module,
DDD + Hexagonal (Ports & Adapters), REST + Kafka + MCP.

This skill is a guide for **analysis and implementation after approval**. Never edit
source code, POMs, configuration or deployment files without first auditing the
current implementation and waiting for explicit user approval.

## Actual repository layout

Parent POM: `pom.xml` (modules below). Each service has its own POM and `src/main/resources/application.yaml`
which is intentionally minimal: services load runtime configuration from the separate
`banking-config-repo` through `optional:configserver:http://localhost:9999`.

| Module | Port | Type | Key responsibilities |
| :--- | :---: | :--- | :--- |
| `config-service` | 9999 | Config Server | Serves config from GitHub repo `banking-config-repo`; runs on `127.0.0.1` |
| `discovery-service` | 8761 | Eureka Server | Service registry, does not register itself |
| `gateway-service` | 8888 | WebFlux Gateway | Single external entry, `lb://` routes, OAuth2 Resource Server, aggregated Swagger UI |
| `customer-service` | 8080 | MVC + JPA | Customers (`customerdb`), Flyway, RBAC on service layer, MCP server (`/mcp`) |
| `account-service` | 8081 | MVC + JPA | Accounts (`accountdb`), Flyway, Caffeine cache, `@Idempotent` AOP, Kafka producer, MCP server (`/mcp`) |
| `transaction-service` | 8082 | MVC + JPA | Deposits/withdrawals/transfers (`transactiondb`), Flyway, saga compensation, Resilience4j, OAuth2 client |
| `chatboot-service` | 8083 | MVC + Spring AI | AI assistant, ChatMemory, MCP client to customer/account, user JWT propagation |
| `notification-service` | 8084 | Kafka consumer + Mail | Consumes `account-events` (`group-id: notification-group`), Thymeleaf HTML email to Mailpit |

Local infrastructure is in `docker-compose.yaml`: PostgreSQL 17 (ports 5432/5433/5434),
Kafka 4.0 KRaft (9092, internal 19092), Kafka UI (8090), Keycloak 26.8.4 (8180, loopback only),
Mailpit (1025/8025), pgAdmin (5050). There are **no Dockerfiles, no application containers,
no CI workflows and no Kubernetes manifests** yet.

## Service package conventions

Hexagonal boundaries are enforced by package layout. Do not leak framework or adapter
types into `domain` or `application`.

- `domain/` — pure models, value objects, events, exceptions (e.g. `Account`, `AccountId`,
  `AccountOpenedEvent`, `InsufficientFundsException`). No Spring/JPA annotations here.
- `application/ports/inbound` or `application/port/in` — use case interfaces and commands.
  Note: `customer-service`/`account-service` use `application/ports/inbound` and
  `application/ports/outbound`; `transaction-service` uses `application/port/in` and
  `application/port/out`. Match the existing module convention; do not rename packages
  as a side effect of another change.
- `application/services` or `application/service` — orchestration; `@Transactional` and
  method security belong here, not in controllers.
- `infrastructure/in/rest` (transaction: `infrastructure/adapter/in/rest`) — REST
  controllers, DTOs, exception handlers. DTOs map to/from domain; never expose JPA entities.
- `infrastructure/in/mcp` — `@McpTool` adapters that delegate to the same inbound ports.
  MCP tools are another input adapter, not a bypass around application rules.
- `infrastructure/out/persistence` — JPA entities, repositories, persistence adapters.
- `infrastructure/out/client` / `adapter/out/client` — REST clients to other services
  with OAuth2 Client Credentials (account → customer, transaction → account).
- `infrastructure/out/messaging` — Kafka producers (`account-service`).
  `notification-service` has `infrastructure/in/messaging/AccountEventsListener`.
- `infrastructure/config` (or `config` in `chatboot-service`) — Spring configuration.
- Migrations live in `src/main/resources/db/migration/V<n>__<description>.sql`. Applied
  migrations are immutable; add a new version instead of editing an old one.

## Cross-service flows that must stay intact

- **REST sync**: Gateway routes `/api/v1/customers/**`, `/api/v1/accounts/**`,
  `/api/v1/transactions/**`, `/chat/**`, docs routes. Routes are defined in
  `banking-config-repo/gateway-service.yml`, not in `gateway-service/src/main/resources`.
- **Service-to-service auth**: `account-service` → `customer-service` and
  `transaction-service` → `account-service` use OAuth2 Client Credentials through
  `RestClient` interceptors; chatbot calls customer/account MCP with propagated user JWT
  and falls back to client credentials outside a user request.
- **Kafka**: `account-service` publishes `AccountOpenedEvent` to topic `account-events`
  keyed by `accountId`. `notification-service` consumes with Jackson deserialization and
  configured trusted package. Events must contain enough data to avoid extra sync calls.
- **Saga**: `TransactionService.transfer` debits source, credits destination, compensates
  source if credit fails, and records final status. Preserve compensation behavior and
  its tests when touching transactions.
- **Idempotency**: `@Idempotent` on deposit/withdraw in `account-service` uses the
  `Idempotency-Key` header, SHA-256 payload hash, and DB record status `PENDING`/`COMPLETED`
  (`idempotency` table). Any new retry-sensitive endpoint should follow this pattern.
- **Resilience**: Resilience4j circuit breaker instances `customer-service` and
  `account-service` are configured in `banking-config-repo`.
- **AI/MCP**: `chatboot-service` uses Spring AI `ChatClient` + `MessageChatMemoryAdvisor`
  with conversation IDs scoped by JWT subject (`EbankAIAgent.scopedConversationId`).
  `McpUserTokenContext` propagates the user Bearer token per request.

## Configuration ownership (`banking-config-repo`)

Runtime configuration (ports, datasource URLs, Flyway, OAuth2 issuer/audiences, OAuth2
client registrations, gateway routes, Kafka broker/producer/consumer settings, mail,
Resilience4j, MCP server/client, AI model) lives in the **separate** repository
`banking-config-repo` (Git URI configured in `config-service/src/main/resources/application.yaml`;
a local clone may exist at `../banking-config-repo`).

Rules when a change needs configuration:

1. Decide whether the property belongs in the service's local bootstrap YAML or in
   `banking-config-repo` (service-specific vs shared `application.yml`).
2. Treat a config-repo change as a separate deliverable and ask for approval; do not
   assume the remote GitHub repo is writable or that local edits are deployed.
3. Never put secrets in config files. Reference environment variables as done for
   `${BANKING_ACCOUNT_SERVICE_CLIENT_SECRET}`, `${BANKING_TRANSACTION_SERVICE_CLIENT_SECRET}`,
   `${BANKING_CHATBOOT_SERVICE_CLIENT_SECRET}`, `${OPENAI_API_KEY}`.
4. Remember services currently use `127.0.0.1` bind addresses and localhost URLs in the
   config repo. Container/Kubernetes work requires profile-specific overrides, not
   rewriting dev defaults blindly.

## Workflow (mandatory for any significant change)

1. **Audit** the relevant modules, ports, adapters, config in `banking-config-repo`,
   existing tests, and `docker-compose.yaml`. Quote concrete file paths.
2. **Identify** the owning service, domain invariants, inbound/outbound ports, affected
   contracts (REST DTOs, Kafka event schema, MCP tool signatures), and cross-service effects.
3. **Present an implementation plan** with files to create/modify, migration/config
   changes, test plan and risks. State explicitly what you will not change.
4. **Wait for explicit approval** before editing anything.
5. **Implement incrementally**, matching existing naming and package conventions,
   avoiding new dependencies unless justified (no new library for something Spring
   already provides; never add a dependency just for convenience).
6. **Validate** with the smallest relevant tests first, then module/full build where
   feasible (see `testing-quality` skill). Do not claim success without observed output.
7. **Report** changed files, behavior, config-repo follow-ups, and how to verify.

## Design constraints

- Preserve service boundaries and database-per-service. Do not add cross-service DB access.
- Do not bypass application ports from controllers or MCP adapters.
- Keep synchronous inter-service calls minimal; use Kafka for asynchronous side effects
  where the existing design does (notifications).
- New REST endpoints stay under existing `/api/v1/...` conventions with Bean Validation.
- New Kafka events follow existing JSON serializer/deserializer setup and include a stable
  identifier; avoid breaking existing event field names consumed by `notification-service`.
- Do not modify security, persistence or messaging architecture as part of an unrelated
  feature; split such changes into their own audited task.
- Ignore generated/local artifacts (`target/`, `.local/`, `.idea/`, `.env`); never commit them.

## Useful inspection commands

```bash
git status --short
find . -path '*/src/main/java/*' -name '*.java' | sort
find . -path '*/src/test/java/*' -name '*.java' | sort
cat pom.xml
cat docker-compose.yaml
# If local config clone exists:
find ../banking-config-repo -maxdepth 1 -type f | sort
```
