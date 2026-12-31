# Banking App Microservices

## Project Context

This is a Java 25 / Spring Boot 4.1.1 / Spring Cloud 2025.1.2 / Spring AI 2.0.1
Maven multi-module microservices banking application.

Stack:
- Spring Boot and Spring Cloud
- Spring Cloud Gateway (WebFlux, port 8888)
- Eureka Discovery (port 8761)
- Spring Cloud Config (port 9999)
- PostgreSQL 17 with Flyway (database per service)
- Apache Kafka 4.0 KRaft (`account-events`, producer in `account-service`, consumer in `notification-service`)
- Keycloak 26.8.4 for OAuth2 / OIDC authentication and authorization
- Spring AI and MCP (server in customer/account, client in chatbot)
- Docker and Docker Compose (local infrastructure only today)

Architecture:
- Microservices
- Domain-Driven Design (DDD)
- Hexagonal Architecture (Ports & Adapters)
- REST communication with OAuth2 Client Credentials for service-to-service calls
- Event-driven communication with Kafka
- MCP tools as an additional input adapter in customer/account
- Resilience4j circuit breakers, AOP idempotency in account, saga compensation in transaction

Modules:
`config-service` (9999), `discovery-service` (8761), `gateway-service` (8888),
`customer-service` (8080), `account-service` (8081), `transaction-service` (8082),
`chatboot-service` (8083), `notification-service` (8084).
Ports and most runtime properties come from the external config repository.

Runtime configuration for services lives in the separate repository:
`banking-config-repo` (a local clone may exist at `../banking-config-repo`). Service
`application.yaml` files only contain the service name and optional config-server import
(plus local dev defaults where noted). Changes to ports, datasource, OAuth2 issuer/audiences,
client registrations, Kafka, gateway routes, Resilience4j or MCP config belong in
`banking-config-repo`, treated as a separate change requiring approval. Never put secrets
in either repository; use environment variable references.

Local infrastructure is in `docker-compose.yaml` (PostgreSQL 5432/5433/5434, Kafka 9092,
Kafka UI 8090, Keycloak 8180, Mailpit 1025/8025, pgAdmin 5050). There are no service
Dockerfiles, CI workflows or Kubernetes manifests yet. Local services are started with
`scripts/start-local-services.sh` and stopped with `scripts/stop-local-services.sh`; logs
in `.local/logs` and PIDs in `.local/pids`.

## Engineering Rules

1. Inspect the existing implementation before proposing changes.
2. Preserve the existing architecture unless a change is justified.
3. Avoid unnecessary dependencies and overengineering.
4. Follow SOLID, clean code and separation of concerns.
5. Never introduce hardcoded credentials or secrets.
6. Never expose internal services unnecessarily.
7. Validate changes with tests.
8. Explain important architectural and security decisions.
9. Keep domain/application code free of framework and infrastructure types; adapters
   implement ports and controllers/MCP tools delegate to use cases.
10. Add new Flyway migrations instead of editing applied migrations; never share databases
    across services.
11. Do not commit `.env`, `target/`, `.local/`, `.idea/`, logs or generated artifacts;
    never print or paste secret/token values.
12. Do not disable or weaken security to make tests or local runs pass.
13. Avoid adding test libraries or build tooling without justification and approval.

## Working Method

For every significant task:

1. Analyze the current implementation.
2. Identify missing requirements and risks.
3. Present an implementation plan.
4. Wait for my approval before modifying files.
5. Implement incrementally.
6. Run relevant tests.
7. Explain what changed and how to verify it.

This approval gate applies before modifying source code, POMs, configuration, Docker/CI/
Kubernetes files, or executing deployments or environment-changing commands. Read-only
inspection and documentation requested by the user are allowed.

Do not claim that a feature is secure or production-ready
without evidence.

## Project Skills

Project-local OpenCode skills live in `.opencode/skills/<name>/SKILL.md`:

- `banking-architecture` — use for domain/use-case/port/adapter/REST/Kafka/MCP changes,
  config ownership (`banking-config-repo`) and architectural audits.
- `security-hardening` — use for Keycloak/OAuth2/JWT/RBAC, service-to-service auth,
  chatbot/MCP token propagation, secret handling and security audits/tests.
- `testing-quality` — use for test strategy, adding/running tests, adapter slices,
  integration/security tests and quality gates.
- `deployment-devops` — use for Dockerfiles, Compose profiles, production config/secrets,
  GitHub Actions, Kubernetes, cloud deployment and observability.

Each skill requires an audit and approved implementation plan before significant code or
infrastructure changes and preserves the existing architecture.

## Build and Test Conventions

- Build/test with Maven from the repository root: `mvn clean verify`; module only:
  `mvn -pl <module> -am test`; single test: `mvn -pl <module> test -Dtest=<Class>`.
- DB-backed `@DataJpaTest` integration tests use local PostgreSQL from
  `docker-compose.yaml` (not an embedded DB); ensure infra is running or report tests as
  not executed. Do not add H2/Testcontainers without an approved plan.
- Prefer domain/application unit tests (Mockito/AssertJ), adapter slice tests
  (`@WebMvcTest` + `MockMvcTester`/`@MockitoBean`, `@DataJpaTest`), security tests for
  401/403 and role mapping, and tests for saga compensation, idempotency and MCP behavior.
- Existing test examples to follow: `TransactionServiceTest`, `CustomerAuthorizationTest`,
  `KeycloakRoleMappingTest`, `AccountControllerTest`, `McpClientSecurityConfigTest`,
  `RestClientConfigTest`.
