---
name: deployment-devops
description: >-
  Audit, design and implement containerization, Docker Compose, production configuration,
  GitHub Actions CI/CD, Kubernetes deployment, cloud deployment and observability for the
  Banking App microservices. Use for Dockerfiles, compose profiles, health checks, secrets
  and config externalization, CI pipelines, image publishing, manifests/Helm, monitoring
  and rollback planning. Always requires audit, plan and explicit approval before changes or deployments.
---

# Deployment and DevOps

## Purpose

Progress the Banking App from local `mvn spring-boot:run` development to repeatable,
secure deployment **without overengineering**. Preserve the existing architecture: 8 Spring
Boot services, external `banking-config-repo`, Eureka discovery, Spring Cloud Gateway,
PostgreSQL per service, Kafka KRaft, Keycloak, Mailpit (dev).

**Hard gate:** never write deployment files, run builds that modify images/registries,
start/stop infrastructure, or execute any deployment without first auditing the current
state, presenting a plan, and receiving explicit user approval. Never commit `.env` or any
secret; never print `.env` values.

## Actual current state (verified)

- `docker-compose.yaml` runs **infrastructure only**: 3 PostgreSQL 17 containers
  (`5432/5433/5434`), pgAdmin (`5050`), Kafka 4.0 KRaft (`9092`, internal `19092`),
  Kafka UI (`8090`), Mailpit (`1025/8025`), Keycloak 26.8.4 (`127.0.0.1:8180`, `start-dev`).
  It contains dev credentials for local databases/pgAdmin and Keycloak admin from `.env`
  (`KEYCLOAK_ADMIN_USERNAME`, `KEYCLOAK_ADMIN_PASSWORD`). It is a **local dev** file, not
  production config.
- **No service Dockerfiles, no `.dockerignore`, no application services in Compose, no
  production profiles, no GitHub Actions workflows, no Kubernetes manifests/Helm charts,
  no monitoring stack, no images registry setup.**
- Local startup uses `scripts/start-local-services.sh` (runs `mvn -pl <service> spring-boot:run`
  in dependency order: config 9999 → discovery 8761 → customer 8080 → account 8081 →
  transaction 8082 → chatboot 8083 → notification 8084 → gateway 8888; waits for
  `/actuator/health`; logs `.local/logs`, PIDs `.local/pids`). Stop script:
  `scripts/stop-local-services.sh`.
- Runtime config comes from `banking-config-repo` via `config-service` (`config-service`
  reads `https://github.com/Abdlatif-nabgha/banking-config-repo`, default branch `main`);
  each service imports `optional:configserver:http://localhost:9999`. Local clones may be
  at `../banking-config-repo`.
- Important containerization constraint discovered in config repo: most services set
  `server.address: 127.0.0.1` and `localhost` URLs for DB/Kafka/Keycloak/Eureka/MCP.
  Containers need `0.0.0.0` bind and service DNS names via profile-specific overrides in
  `banking-config-repo` or environment variables — **not** by breaking local dev defaults.
- `chatboot-service` local bootstrap imports optional `.env` files; notification local yaml
  has mail host/port defaults. `.env` is gitignored; `.local/`, `target/`, `.idea/` ignored.
- Java 25 / Maven parent `pom.xml`; each module builds a Boot executable jar with
  `spring-boot-maven-plugin`. `notification-service` includes `native-maven-plugin` but no
  native build is configured/required.
- Tests: some integration tests expect local Postgres (`account-service`), context tests
  exist for all modules; no Testcontainers. CI test strategy must account for this (see
  `testing-quality` skill; adding services to CI or Testcontainers requires plan/approval).

## Target phases (implement only approved phases, incrementally)

### Phase 0 — Audit and plan
Inspect Compose, scripts, POMs, config repo, tests, `.env` variable names only (not values),
and git ignore. Produce an environment matrix (dev vs CI vs staging/prod), list gaps, and
propose minimal phased deliverables with risks. Wait for approval.

### Phase 1 — Application containerization
- One reusable multi-stage Dockerfile convention (or per-service Dockerfiles) using Maven
  build stage (Java 25) and slim JRE 25 runtime stage, non-root user, layered Boot jar
  (`layertools`) where practical, `JAVA_OPTS`/`JAVA_TOOL_OPTIONS` configurable, no secrets
  baked in, `.dockerignore` excluding `.git`, `target`, `.env`, `.idea`, `.local`, logs.
- Add container health checks using `/actuator/health` and ensure readiness/liveness later
  map to actuator health groups; do not expose internal service ports publicly.
- Validate by building one service image and running it against Compose infra with
  `SPRING_PROFILES_ACTIVE` / env overrides; do not start/stop services without approval if
  environment state matters. Never run `docker compose down -v` without explicit approval.

### Phase 2 — Compose for local full stack
- Keep dev infra Compose separate from production-like configuration; optionally add
  Compose profiles/services for apps rather than mixing production settings into the
  current dev file. Use env vars/secret files, no embedded credentials for non-dev.
- Handle startup order with health checks (`depends_on: condition: service_healthy`) and
  keep config-server/discovery first. Remember `server.address` override needed inside
  containers. Do not expose PostgreSQL/Kafka/Keycloak admin consoles externally in
  production-like profiles.

### Phase 3 — Configuration and secrets
- Keep `banking-config-repo` as config source of truth. Introduce profile-specific files
  (e.g., `application-docker.yml`, `application-k8s.yml`, `application-prod.yml`) only as
  needed; config-repo changes are a separate approval item and must not contain secrets.
- Secrets via environment variables, Docker/K8s Secrets, or external secret manager for
  cloud; never bake into images/config Git/logs. Local dev `.env` stays untracked.
- Ensure production Keycloak uses real hostname/TLS and non-dev startup (not `start-dev`),
  no demo users/passwords; production database credentials rotated/secret-managed.

### Phase 4 — CI with GitHub Actions
- Minimal workflows: e.g. `ci.yml` on pull_request/push to main with JDK 25 + Maven cache;
  run `mvn -B verify` (or approved variant). If DB-backed tests are included, add Postgres
  service containers with health checks and test-specific overrides; do not add Testcontainers
  unless approved. Build and optionally verify Docker images with `docker build` (no push on PR).
- Separate `publish` only after CI passes on main/tags: build/push images to GHCR or
  approved registry with `permissions: packages: write`, immutable tags (git SHA + semver),
  login with `GITHUB_TOKEN`; never echo secrets. Add dependency/security scanning only if
  approved and lightweight (e.g., Maven dependency check or Dependabot) — avoid heavy
  unrequested tooling.
- Use path filters/job matrix sensibly; do not duplicate full builds excessively.
- Do not add deployment workflows until Kubernetes/cloud target is approved.

### Phase 5 — Kubernetes
- Manifests or Helm: choose simplest agreed option (raw Kustomize/manifests or Helm; don't
  add both). Create Deployments/Services for each service, ConfigMaps or config-server
  integration, Secrets references (never inline values), readiness/liveness/startup probes
  on actuator health, resource requests/limits, non-root security context, NetworkPolicies
  restricting ingress to gateway and required service-to-service paths, Ingress only for
  gateway. Stateful infra in cluster only if explicitly required; otherwise use managed
  Postgres/Kafka/Keycloak or external endpoints via config repo.
- Handle Eureka vs Kubernetes discovery deliberately; do not introduce duplicate discovery
  complexity without justification. Keep gateway routes target-resolution valid.
- Verify with `kubectl apply --dry-run=client`/`kubectl kustomize`/`helm template` locally
  if available; actual cluster deploy only with explicit approval and documented rollback.

### Phase 6 — Cloud, monitoring and observability
- Choose a minimal target architecture after approval (managed Postgres/Kafka/Keycloak,
  container runtime/Ingress, secret manager). Avoid vendor-specific sprawl.
- Observability: Actuator health/metrics, Micrometer + Prometheus and OpenTelemetry only if
  approved and justified; centralized logs; dashboards/alerts for critical flows (gateway
  errors, circuit breaker state, Kafka consumer lag, notification failures, service health).
  Expose only health publicly; secure metrics/admin endpoints.
- Document runbooks: deploy, rollback (image tag/rollout undo), backup/restore assumptions,
  secret rotation, incident checks. Never claim production-ready without test/deploy evidence.

## Rules

- Inspect current files before proposing changes; quote actual paths/state.
- Preserve existing local dev workflow (`scripts/*`, Compose infra, config repo).
- Avoid unnecessary dependencies, tools, or multi-environment sprawl.
- No secrets in Dockerfiles, images, Compose committed files, CI logs, manifests, or docs.
- Do not expose Postgres, Kafka, Keycloak admin, Eureka, Config Server or business services
  publicly; only gateway should be public.
- Use non-root containers, health checks, resource limits, pinned image versions/digests.
- Separate dev/staging/prod configuration; production uses TLS and managed secrets.
- Always produce a plan and wait for approval before implementation; never deploy or run
  destructive Docker/Kubernetes commands without explicit approval.
- Provide verification commands and rollback steps with every change.
