---
name: security-hardening
description: >-
  Audit, complete and verify authentication, authorization and service-to-service security
  across the Banking App microservices. Use for Keycloak/OAuth2/JWT/RBAC changes, 401/403
  issues, MCP or AI token propagation, service account permissions, secret handling, CORS/CSRF,
  endpoint exposure, and security tests. Never disables security to make tests pass.
---

# Security Hardening

## Purpose

Harden and verify the existing Spring Security + Keycloak setup **without breaking the
microservice architecture** and **without claiming security without evidence**.

Mandatory gate: for any significant security change, audit the current implementation,
list findings by severity with file paths, present an implementation plan, and **wait for
explicit user approval** before editing code, configuration or Keycloak-related settings.
Never deploy or run infrastructure-changing commands without approval. Never print,
commit, or paste secrets/tokens (including `.env` values).

## Actual security architecture

- Identity provider: Keycloak 26.8.4 (dev container, realm `banking`,
  `http://localhost:8180/realms/banking`), clients seen in docs/config: `banking-account-service`,
  `banking-transaction-service`, `banking-chatboot-service` (client credentials),
  plus demo/other clients such as `banking-postman`; OIDC realm roles include
  `BANKING_ADMIN`, `BANKING_TELLER`, `BANKING_AUDITOR` (customer service) and
  `CLIENT`, `CONSEILLER` described in README for the credit extension (not yet implemented).
- **Gateway** (`gateway-service/.../config/SecurityConfig.java`): WebFlux
  `SecurityWebFilterChain`, stateless, CSRF disabled, JWT OAuth2 Resource Server with
  default converter. Permits `/actuator/health/**` and Swagger/OpenAPI paths only;
  everything else authenticated. It does **not** perform role-based route authorization.
- **Business services** (`customer`, `account`, `transaction`, `chatboot`):
  Servlet `SecurityFilterChain`, stateless, CSRF disabled, HTTP Basic/form disabled,
  JWT OAuth2 Resource Server. All permit health + Swagger (chatboot permits only health)
  and require authentication for everything else.
- **RBAC**: only `customer-service` enables method security (`@EnableMethodSecurity`) and
  applies `@PreAuthorize` in `CustomerService`:
  - read (`findAll`, `findById`): ADMIN, TELLER, AUDITOR
  - create/update/patch: ADMIN, TELLER
  - delete: ADMIN
  Role mapping in `customer-service/.../SecurityConfig.java` extracts `realm_access.roles`,
  keeps only the three `BANKING_*` roles as `ROLE_<role>`, preserves scope authorities, and
  deliberately strips realm roles for tokens whose `azp`/`client_id` is
  `banking-chatboot-service` (to prevent machine tokens gaining employee RBAC).
  `account-service` and `transaction-service` enforce authentication only today; their
  endpoints and MCP tools have no role rules in the inspected code.
- **MCP**: `customer-service` and `account-service` expose `@McpTool` adapters that
  delegate to use cases. MCP endpoints fall under `anyRequest().authenticated()`. Because
  method security is on the application service, customer MCP calls are still subject to
  `@PreAuthorize`, while account MCP calls currently rely only on authentication.
- **Service-to-service REST**: OAuth2 Client Credentials via
  `OAuth2ClientHttpRequestInterceptor` with dedicated Keycloak client registrations:
  `account-service` → `customer-service` (`CustomerServiceOAuth2ClientConfig`),
  `transaction-service` → `account-service` (`OAuth2ClientConfig`, `RestClientConfig`).
  Secrets come from env vars referenced in `banking-config-repo`
  (`BANKING_ACCOUNT_SERVICE_CLIENT_SECRET`, `BANKING_TRANSACTION_SERVICE_CLIENT_SECRET`,
  `BANKING_CHATBOOT_SERVICE_CLIENT_SECRET`); they must never be hardcoded.
- **Chatbot/MCP propagation**: `McpClientSecurityConfig` adds a `McpClientCustomizer`
  and request customizer that sends the authenticated user's Bearer token from
  `McpUserTokenContext` (ThreadLocal, restored/removed in `withAccessToken`); when no
  user token exists it falls back to `chatboot-service` client credentials. If a token is
  present but malformed it fails instead of falling back. `EbankAIAgent` scopes chat
  conversation memory by JWT subject; `EbankChatBotController` passes `jwt.getTokenValue()`.
- **JWT validation config** lives in `banking-config-repo`: services set
  `spring.security.oauth2.resourceserver.jwt.issuer-uri` and `audiences: [banking-api]`,
  and client registrations use `client_secret_basic`. Local service configs contain no
  secrets.

## Known risks to verify during an audit (do not treat as already fixed)

Check these against the current files before proposing fixes; some may already be addressed:

1. **Authorization coverage**: account/transaction services only require authentication;
   define endpoint/tool permission matrix and add RBAC/least-privilege where appropriate,
   especially MCP tools exposing deposit/withdraw/account creation.
2. **Service-token semantics**: client-credentials tokens may carry realm roles from
   Keycloak service accounts; verify audience, `azp`/`client_id`, and scopes so a service
   token cannot act as an employee across services. Preserve the chatbot-token exclusion.
3. **JWT validation**: verify issuer, audience (`banking-api`), signature (JWKS), clock
   skew and key rotation against real Keycloak tokens; add automated tests for wrong
   audience/issuer/expired/tampered tokens.
4. **Direct exposure**: documented deployment binds services to `127.0.0.1` locally, but
   container/K8s work must keep internal services private and expose only the gateway.
   Swagger/health are public by design in dev; evaluate exposure in prod.
5. **CSRF/CORS**: stateless APIs disable CSRF; there is no CORS configuration in
   inspected services. Add explicit CORS only for known origins if a browser client needs it;
   avoid wildcard origins with credentials.
6. **Secret handling**: `.env` is gitignored; `docker-compose.yaml` currently embeds local
   dev DB and pgAdmin credentials and Keycloak `start-dev`; config repo embeds local DB
   passwords. Treat as local-dev findings and plan env/secret references for non-dev;
   never copy values into docs, logs, commits or error responses.
7. **Token/PII leakage**: `McpUserTokenContext` stores raw Bearer tokens in ThreadLocal;
   with virtual threads/async/reactive boundaries verify context scope and cleanup. Ensure
   tokens/JWTs are never logged, and reasoning metadata stripping in `EbankAIAgent` remains.
8. **Error handling**: inspect `GlobalExceptionHandler` classes for stack traces, internal
   exception messages or PII leakage; return consistent 401/403/404/409/422/503 semantics.
9. **Actuator/management**: config repo exposes only `health` with `show-details: never`;
   keep it that way unless monitoring requires authenticated metrics.
10. **Config server**: `config-service` is unauthenticated and serves config from a Git
    repo; for production consider protected transport/access and secret externalization
    only if justified by deployment architecture.
11. **Keycloak production**: `start-dev`, HTTP localhost and default demo users are dev-only;
    production needs TLS, hostname configuration, real clients/roles and no demo credentials.

## Audit workflow

1. Read the actual security configs for gateway and every service, the config repo
   security entries, filters/interceptors, MCP config, exception handlers and tests.
2. Build an endpoint × role/token-type access matrix (include `/mcp`, `/chat`, actuator, docs).
3. List findings with severity, evidence (file:line), impact and minimal remediation.
4. Propose a staged plan (one control per increment) with tests and rollback/verification.
5. **Stop and wait for approval.**
6. Implement only approved increments; keep changes minimal and consistent with existing
   Spring Security idioms; no new dependencies unless justified and approved.
7. Add/adjust security tests (see `testing-quality`): 401 without token, 403 wrong role,
   allowed role succeeds, service token cannot access employee-only operations, MCP path
   authorization, audience/issuer rejection. Use MockMvc/WebTestClient with mock JWT or
   `SecurityMockMvcRequestPostProcessers.jwt()`; do not call a live Keycloak in unit tests.
8. Report evidence: commands run, test names/results, remaining risks. Only call a control
   "verified" if a test or observed output demonstrates it.

## Rules

- Do not disable security, CSRF/stateless protections, or authentication to make tests pass.
- Do not trust the gateway as the only enforcement point; authorize inside each service.
- Do not give service accounts broad realm roles; respect employee JWT vs machine token separation.
- Do not weaken existing tests; preserve `KeycloakRoleMappingTest`, `CustomerAuthorizationTest`,
  `McpClientSecurityConfigTest`, `McpUserTokenContextTest`, `RestClientConfigTest`.
- Do not add hardcoded credentials, client secrets, API keys or tokens anywhere.
- Do not execute deployments, seed Keycloak users, or change realm settings without approval.
- When a change requires `banking-config-repo` (issuer, audiences, clients, scopes), call it
  out explicitly as a separate config-repo change; do not edit the remote repo blindly.

## Useful references

```
gateway-service/src/main/java/com/bank/gatewayservice/config/SecurityConfig.java
customer-service/src/main/java/com/bank/customerservice/infrastructure/config/SecurityConfig.java
customer-service/src/main/java/com/bank/customerservice/application/services/CustomerService.java
account-service/src/main/java/com/bank/accountservice/infrastructure/config/*.java
transaction-service/src/main/java/com/bank/transactionservice/infrastructure/config/*.java
chatboot-service/src/main/java/com/bank/chatbootservice/config/*.java
chatboot-service/src/main/java/com/bank/chatbootservice/security/McpUserTokenContext.java
../banking-config-repo/*.yml (if local clone exists)
```
