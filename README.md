# E-Bank — Plateforme Bancaire Distribuée, Sécurisée & Assistée par IA

Plateforme bancaire cloud-native en architecture **microservices** construite avec **Java 25**, **Spring Boot 4.1.1**, **Spring Cloud 2025.1.2**, **Spring AI 2.0.1**, **Apache Kafka (KRaft)** et **Keycloak (OAuth 2.0 / OpenID Connect)**.

Le projet combine les principes **DDD (Domain-Driven Design)** et **Architecture Hexagonale (Ports & Adaptateurs)** pour isoler strictement la logique métier des frameworks, expose ses opérations métier à un assistant IA via le protocole **MCP (Model Context Protocol)**, et sert de socle au **parcours sécurisé de demande de crédit** (*Projet E-Bank — Travail complémentaire en groupe, Pr. Mohamed YOUSSFI*).

---

## 1. Architecture Générale & Sécurité

### 1.1 Architecture actuelle de la plateforme

```mermaid
flowchart TB
    subgraph Clients["Canaux & Utilisateurs"]
        Web["Client HTTP / Swagger UI<br/>(Angular — Parcours Crédit)"]
        TG["Chatbot Telegram<br/>(Parcours Crédit)"]
    end

    subgraph IAM["Identité & Sécurité"]
        KC["Keycloak 26.8<br/>(OAuth 2.0 / OIDC — :8180)"]
    end

    subgraph Edge["Point d'entrée & Gouvernance"]
        GW["API Gateway (:8888)<br/>OAuth2 Resource Server (JWT)"]
        Eureka["Discovery Service<br/>Eureka (:8761)"]
        Config["Config Service<br/>Git Config Server (:9999)"]
    end

    subgraph Core["Microservices Métiers (OAuth2 Resource Servers)"]
        Customer["Customer Service (:8080)<br/>RBAC + MCP Server (/mcp)"]
        Account["Account Service (:8081)<br/>Cache + Idempotency + MCP Server (/mcp)"]
        Transaction["Transaction Service (:8082)<br/>Saga + Circuit Breaker"]
        Chatbot["Chatbot Service (:8083)<br/>Spring AI + MCP Client"]
        Notification["Notification Service (:8084)<br/>Kafka Consumer + Thymeleaf"]
    end

    subgraph Infra["Infrastructure & Persistance"]
        DB1[("PostgreSQL<br/>customerdb :5432")]
        DB2[("PostgreSQL<br/>accountdb :5433")]
        DB3[("PostgreSQL<br/>transactiondb :5434")]
        Kafka[("Apache Kafka KRaft (:9092)<br/>Topic: account-events")]
        Mail["Mailpit SMTP (:1025)<br/>Web UI (:8025)"]
    end

    Web -->|"1. Login OIDC / Obtention JWT"| KC
    Web -->|"2. Bearer JWT"| GW
    TG -. "Échange conversationnel" .-> Chatbot

    GW -->|"Validation JWKS"| KC
    GW --> Customer
    GW --> Account
    GW --> Transaction
    GW --> Chatbot

    Account -->|"REST + OAuth2 Client Credentials"| Customer
    Transaction -->|"REST + OAuth2 Client Credentials"| Account
    Chatbot -->|"MCP Streamable HTTP<br/>(Propagation JWT utilisateur / Client Credentials)"| Customer
    Chatbot -->|"MCP Streamable HTTP"| Account

    Customer --> DB1
    Account --> DB2
    Transaction --> DB3

    Account -->|"AccountOpenedEvent<br/>(Key: accountId)"| Kafka
    Kafka -->|"Group: notification-group"| Notification
    Notification --> Mail

    GW -. "Découverte" .-> Eureka
    Core -. "Enregistrement" .-> Eureka
    Core -. "Configuration centralisée" .-> Config
```

### 1.2 Catalogue des microservices

| Service | Port | Rôle & Responsabilité | Sécurité & Protocoles |
| :--- | :---: | :--- | :--- |
| `config-service` | `9999` | Serveur de configuration centralisée (dépôt Git externe). | Spring Cloud Config |
| `discovery-service` | `8761` | Annuaire de services Eureka. | Netflix Eureka |
| `gateway-service` | `8888` | Point d’entrée unique, routage dynamique (`lb://`) et agrégation Swagger UI. | WebFlux OAuth2 Resource Server (JWT) |
| `customer-service` | `8080` | Gestion du domaine client (`customerdb`). | JWT + `@EnableMethodSecurity` (RBAC) + MCP Server |
| `account-service` | `8081` | Gestion des comptes, soldes, pagination, cache Caffeine, idempotence AOP (`accountdb`). | JWT + OAuth2 Client Credentials + MCP Server + Kafka Producer |
| `transaction-service` | `8082` | Dépôts, retraits, virements (Saga) et historique (`transactiondb`). | JWT + OAuth2 Client Credentials + Circuit Breaker |
| `chatboot-service` | `8083` | Assistant bancaire IA (Spring AI, mémoire conversationnelle, client MCP). | JWT + Propagation Bearer JWT vers MCP / Fallback Client Credentials |
| `notification-service` | `8084` | Consommation des événements Kafka et envoi d'emails HTML (Thymeleaf / Mailpit). | Kafka Consumer (`notification-group`), prêt pour GraalVM Native / Spring AOT |

---

## 2. Sécurité : Keycloak, Authentification & Autorisation

La plateforme applique une approche **Defense-in-Depth** basée sur **Keycloak 26.8.4**, **OAuth 2.0** et **OpenID Connect (OIDC)** en mode **stateless** (`SessionCreationPolicy.STATELESS`, CSRF désactivé sur les API REST).

### 2.1 Authentification (OAuth 2.0 / OIDC & JWT)

1. **Émission des jetons** : Keycloak (`http://127.0.0.1:8180`) authentifie les utilisateurs (via OpenID Connect) et les services techniques (via *Client Credentials Grant*) et signe des **JWT**.
2. **Validation au niveau de l'API Gateway** (`gateway-service/.../SecurityConfig.java`) :
   - Toutes les routes applicatives exigent un `Bearer JWT` valide vérifié auprès de Keycloak.
   - Seuls `/actuator/health/**` et les endpoints Swagger/OpenAPI (`/swagger-ui/**`, `/v3/api-docs/**`) restent accessibles publiquement pour la supervision et la documentation.
3. **Validation au niveau de chaque microservice** (`customer-service`, `account-service`, `transaction-service`, `chatboot-service`) :
   - Chaque microservice est configuré en **OAuth2 Resource Server** : même en cas d'appel direct hors Gateway, aucun endpoint métier n'est accessible sans JWT valide.

### 2.2 Autorisation & RBAC (Contrôle d'accès basé sur les rôles)

Dans `customer-service`, l'autorisation est appliquée côté serveur au niveau de la couche applicative via `@EnableMethodSecurity` et `@PreAuthorize` :

- Un convertisseur personnalisé (`JwtAuthenticationConverter` dans `customer-service/.../SecurityConfig.java`) extrait les rôles Keycloak depuis la claim `realm_access.roles` et les mappe en autorités Spring Security (`ROLE_<ROLE>`).
- **Matrice des permissions (`CustomerService`)** :

| Opération | `BANKING_ADMIN` | `BANKING_TELLER` | `BANKING_AUDITOR` |
| :--- | :---: | :---: | :---: |
| Consulter les clients (`findAll`, `findById`) | ✅ | ✅ | ✅ |
| Créer / Modifier un client (`create`, `update`, `patch`) | ✅ | ✅ | ❌ (`403 Forbidden`) |
| Supprimer un client (`delete`) | ✅ | ❌ (`403 Forbidden`) | ❌ (`403 Forbidden`) |

### 2.3 Sécurité Inter-Services (M2M) & Propagation MCP

- **Appels REST inter-services (*OAuth 2.0 Client Credentials*)** :
  - `account-service` → `customer-service` (`CustomerServiceOAuth2ClientConfig.java`) : un `OAuth2ClientHttpRequestInterceptor` obtient automatiquement un jeton de service auprès de Keycloak pour vérifier l'existence d'un client.
  - `transaction-service` → `account-service` (`OAuth2ClientConfig.java`) : utilise `OAuth2AuthorizedClientManager` en *client_credentials* pour sécuriser les débits/crédits distribués.
- **Sécurité des appels MCP (`chatboot-service`)** :
  - `McpUserTokenContext` et `McpClientSecurityConfig` propagent le **Bearer JWT de l'utilisateur authentifié** dans les appels **MCP Streamable HTTP** vers `customer-service` et `account-service` afin que les droits RBAC de l'utilisateur s'appliquent également lorsqu'il passe par l'agent IA.
  - Lors de l'initialisation technique du client MCP (hors contexte requête utilisateur), le service bascule automatiquement sur le flux **OAuth2 Client Credentials** (`chatboot-service`).

![Configuration des clients OpenID Connect dans le realm Keycloak banking](screens/keycloak.png)

*Console d'administration Keycloak — Realm `banking` avec les clients OpenID Connect dédiés (`banking-account-service`, `banking-chatboot-service`, `banking-transaction-service`, `banking-postman`).*

---

## 3. Architecture Hexagonale (Ports & Adaptateurs) & DDD

Chaque microservice métier isole son **domaine** (règles métier pures, entités, objets-valeurs, exceptions et événements) des détails d'infrastructure (REST, JPA, Feign, Kafka, MCP, SMTP).

![Diagramme de l’architecture hexagonale — ports et adaptateurs](<screens/ports&adapters.webp>)

Exemple dans `account-service` :
- **Domaine** (`domain/model`, `domain/event`, `domain/exception`) : `Account`, `AccountId`, `AccountType`, `AccountStatus`, `AccountOpenedEvent` — applique les invariants métier (solde suffisant au retrait, solde nul obligatoire à la clôture).
- **Ports entrants** (`application/ports/inbound`) : `AccountUseCase`, `OpenAccountCommand`.
- **Ports sortants** (`application/ports/outbound`) : `AccountRepositoryPort`, `CustomerVerificationPort`, `AccountEventPublisherPort`.
- **Adaptateurs entrants** (`infrastructure/in`) : `AccountController` (REST) et `AccountMcpAdapter` (`@McpTool` pour l'agent IA).
- **Adaptateurs sortants** (`infrastructure/out`) : `AccountPersistenceAdapter` (PostgreSQL/JPA), `CustomerRestAdapter` (REST OAuth2 + Circuit Breaker) et `KafkaAccountEventPublisher` (Kafka).

---

## 4. Patterns Clés & Performance

- **Saga avec compensation (`transaction-service`)** : Lors d'un virement (`TransactionService.transfer`), le débit source est suivi du crédit destinataire. En cas d'échec du crédit, une compensation recrédite automatiquement le compte source et enregistre l'état final (`COMPLETED` ou `FAILED`).
- **Idempotence par AOP (`account-service`)** : Annotation personnalisée `@Idempotent` avec hachage SHA-256 pour empêcher les doubles débits ou dépôts en cas de réessai réseau.
- **Circuit Breaker (`Resilience4j`)** : Protection des appels synchrones `account-service → customer-service` et `transaction-service → account-service` avec fallbacks dédiés.
- **Architecture Événementielle (Apache Kafka KRaft)** :
  - Broker Kafka 4.0 en mode **KRaft** (sans ZooKeeper), `INTERNAL://kafka:19092` et `EXTERNAL://localhost:9092`.
  - Publication d'`AccountOpenedEvent` sur le topic `account-events` avec `accountId` comme clé Kafka (garantissant l'ordre par compte).
  - Consommation par `notification-service` (`groupId = notification-group`) et génération d'emails HTML via Thymeleaf vers Mailpit.
- **Cache & Virtual Threads** : Spring Cache (`@Cacheable`, `@CachePut`, `@CacheEvict`) avec Caffeine (et pattern Decorator dans `transaction-service` pour préserver la pureté hexagonale) + Java 25 Virtual Threads (`spring.threads.virtual.enabled=true`).
- **Assistant IA & MCP (`chatboot-service`)** : `ChatClient` Spring AI, mémoire conversationnelle (`MessageChatMemoryAdvisor`) et appels d'outils distants via MCP Streamable HTTP.

---

## 5. Parcours Sécurisé de Demande de Crédit (Travail Complémentaire en Groupe)

Cette section formalise l'extension **E-Bank — Demande de Crédit** (*Pr. Mohamed YOUSSFI*) s'appuyant sur le socle microservices, Keycloak, MCP et Kafka existant.

### 5.1 Schéma d'architecture cible (Deux canaux, Keycloak, MCP & Kafka)

```mermaid
flowchart LR
    subgraph Canaux["2 Modes de Dépôt"]
        ANG["Frontend Angular<br/>(Espace Client & Tableau de bord Conseiller)"]
        TGB["Chatbot Telegram<br/>(Association identité via session Angular)"]
    end

    KC["Keycloak<br/>OIDC / OAuth 2.0<br/>Rôles: CLIENT, CONSEILLER"]
    GW["API Gateway (:8888)"]
    BOT["Chatbot Service<br/>(Spring AI + MCP Client)"]
    CREDIT["Credit Service<br/>(Spring Boot + PostgreSQL<br/>REST + MCP Server)"]
    KAFKA[("Apache Kafka<br/>Topics: credit-requests, credit-decisions<br/>Clé: reference")]
    NOTIF["Notification Service<br/>(Consommateur Idempotent<br/>eventId unique)"]
    EXT["Extension Groupe<br/>(Audit / Read Model / Suivi MCP / Observabilité)"]

    ANG <-->|"Login OIDC"| KC
    ANG -->|"Bearer JWT (CLIENT / CONSEILLER)"| GW
    GW --> CREDIT
    GW --> NOTIF

    TGB -->|"Montant + Durée + Confirmation explicite"| BOT
    BOT -->|"Outil MCP (identité client vérifiée)"| CREDIT

    CREDIT -->|"1. CreditRequestedEvent (après save DB)"| KAFKA
    CREDIT -->|"2. CreditDecisionEvent (après save DB)"| KAFKA
    KAFKA --> NOTIF
    KAFKA -.-> EXT
    NOTIF -->|"Consultation notifications"| ANG
```

### 5.2 Exigences fonctionnelles & techniques du parcours crédit

| Composant | Spécification |
| :--- | :--- |
| **Microservice de crédit (`credit-service`)** | Base de données dédiée, exposé via `gateway-service`. Statut initial `EN_ATTENTE` avec référence unique. Le conseiller accepte ou refuse avec un motif obligatoire ; la décision est persistée. |
| **Mode 1 : Dépôt Angular** | Client authentifié saisit montant + durée, confirme, reçoit la référence et suit ses demandes dans son espace. |
| **Mode 2 : Dépôt Telegram via MCP** | Association du compte Telegram à l'identité E-Bank depuis une session Angular authentifiée. Le chatbot collecte montant et durée, récapitule, attend une **confirmation explicite** (aucune création si interrompu avant confirmation), puis appelle l'outil MCP de `credit-service`. |
| **Tableau de bord Conseiller (Angular)** | Compteurs (`EN_ATTENTE`, `ACCEPTEE`, `REFUSEE`), délai moyen entre dépôt et décision pour les demandes traitées, et filtre par période de dépôt (unifié sur les 2 canaux). |
| **Événements Kafka & Idempotence** | Publication **après enregistrement en base** avec la **référence de la demande comme clé Kafka**. Chaque événement porte un `eventId` unique : `notification-service` déduplique les messages rejoués pour ne créer qu'une seule notification par décision. |
| **Droits Keycloak (côté serveur)** | **`CLIENT`** : déposer une demande et consulter **uniquement ses propres demandes** (`403` sur les demandes d'un autre client, le tableau de bord ou la décision). **`CONSEILLER`** : consulter et traiter toutes les demandes, accéder au tableau de bord. |
| **Extension au choix du groupe** | Journal d'audit Kafka indépendant / Vue de lecture CQRS alimentée par Kafka / Suivi des demandes par outil MCP Telegram / Observabilité distribuée de bout en bout. |

---

## 6. Configuration de Kafka & Services Locaux

L'infrastructure locale est orchestrée par [`docker-compose.yaml`](docker-compose.yaml) :

| Composant | Image | Port(s) | Accès / Usage |
| :--- | :--- | :--- | :--- |
| **PostgreSQL** (`customer`, `account`, `transaction`) | `postgres:17-alpine` | `5432`, `5433`, `5434` | Bases isolées par microservice (migrations Flyway) |
| **Apache Kafka (KRaft)** | `apache/kafka:4.0.0` | `9092` (externe), `19092` (interne) | Broker + Controller sans ZooKeeper, réplication `1` |
| **Kafka UI** | `provectuslabs/kafka-ui` | `8090` | [http://localhost:8090](http://localhost:8090) — Inspection topics, clés, offsets, rejeu |
| **Keycloak** | `quay.io/keycloak/keycloak:26.8.4` | `8180` | [http://127.0.0.1:8180](http://127.0.0.1:8180) — Console d'administration IAM |
| **Mailpit** | `axllent/mailpit` | `1025` (SMTP), `8025` (UI) | [http://localhost:8025](http://localhost:8025) — Boîte de réception emails HTML |
| **pgAdmin 4** | `dpage/pgadmin4` | `5050` | [http://localhost:5050](http://localhost:5050) (`admin@bank.com` / `admin`) |

Configuration Kafka principale :
- **Bootstrap server** : `localhost:9092` (depuis l'hôte) / `kafka:19092` (entre conteneurs Docker).
- **Sérialisation Producteur** : `StringSerializer` (clé) / `JacksonJsonSerializer` (valeur JSON).
- **Désérialisation Consommateur** : `StringDeserializer` / `JacksonJsonDeserializer` (`spring.json.use.type.headers=false`, `auto-offset-reset=earliest`).

---

## 7. Étapes de Lancement

### Prérequis
- **Java 25**, **Maven 3.9+** et **Docker / Docker Compose**.
- Un fichier `.env` à la racine contenant les variables locales (ex. `OPENAI_API_KEY`, `KEYCLOAK_ADMIN_USERNAME`, `KEYCLOAK_ADMIN_PASSWORD`).

### 1. Démarrer l'infrastructure (Bases, Kafka, Keycloak, Mailpit)
```bash
docker compose up -d
```

### 2. Compiler et exécuter les tests Maven
```bash
mvn clean verify
```

### 3. Démarrer tous les microservices dans l'ordre des dépendances
Un script automatisé démarre chaque service et vérifie son endpoint `/actuator/health` avant de passer au suivant (`config-service` → `discovery-service` → services métier → `gateway-service`) :

```bash
./scripts/start-local-services.sh
```

Pour arrêter proprement tous les services :
```bash
./scripts/stop-local-services.sh
```

- **Swagger UI centralisé (Gateway)** : [http://localhost:8888/swagger-ui.html](http://localhost:8888/swagger-ui.html)
- **Eureka Dashboard** : [http://localhost:8761](http://localhost:8761)
- **Logs locaux** : `.local/logs/<service>.log`

---

## 8. Comptes de Démonstration & Rôles Keycloak

Configurer dans Keycloak (`http://127.0.0.1:8180`) les rôles et utilisateurs de démonstration (données fictives) :

| Profil | Rôle(s) Keycloak | Identifiant démo | Permissions attendues |
| :--- | :--- | :--- | :--- |
| **Admin Banque** | `BANKING_ADMIN` | `admin.bank` | Accès complet (lecture, création, modification, suppression clients) |
| **Guichetier** | `BANKING_TELLER` | `teller.bank` | Lecture, création et mise à jour clients (`403` sur suppression) |
| **Auditeur** | `BANKING_AUDITOR` | `auditor.bank` | Lecture seule (`403` sur création/modification/suppression) |
| **Client Crédit** *(Parcours crédit)* | `CLIENT` | `client1` / `client2` | Déposer une demande (Angular & Telegram), consulter **uniquement** ses demandes et notifications |
| **Conseiller Crédit** *(Parcours crédit)* | `CONSEILLER` | `conseiller1` | Consulter toutes les demandes, accepter/refuser avec motif, accéder au tableau de bord |

> Les mots de passe de démonstration ne sont pas stockés en clair dans le dépôt : définissez-les lors de l'import/configuration de votre realm Keycloak ou via votre fichier `.env` local.

---

## 9. Scénarios à Tester (Checklist de Démonstration)

1. **Sécurité & RBAC (Keycloak + OAuth 2.0)** :
   - Appeler `GET http://localhost:8888/api/v1/customers` sans jeton → vérifier `401 Unauthorized`.
   - S'authentifier avec un rôle `BANKING_AUDITOR` et tenter `POST /api/v1/customers` → vérifier `403 Forbidden`.
   - S'authentifier avec `BANKING_TELLER` et tenter `DELETE /api/v1/customers/{id}` → vérifier `403 Forbidden`.
   - *(Parcours crédit)* Vérifier qu'un `CLIENT` ne peut ni consulter la demande d'un autre client, ni accéder au tableau de bord conseiller, ni prendre de décision (`403 Forbidden`).
2. **Dépôt multi-canal & Confirmation Telegram (MCP)** :
   - Déposer deux demandes distinctes avec le même compte client : une depuis **Angular** et une depuis **Telegram** via MCP.
   - Interrompre une conversation Telegram **avant confirmation explicite** → vérifier qu'aucune demande n'est créée en base.
   - Retrouver les deux demandes dans le tableau de bord conseiller, traiter celle issue de Telegram et vérifier la mise à jour des compteurs, du délai moyen et du statut côté client.
3. **Résilience Kafka & Idempotence des notifications** :
   - Arrêter `notification-service` avant une ouverture de compte ou une décision de crédit.
   - Effectuer l'opération, vérifier la présence de l'événement dans **Kafka UI** (`http://localhost:8090`) avec la bonne clé.
   - Redémarrer `notification-service` → vérifier la réception de la notification (Mailpit / espace Angular).
   - **Rejouer** le même événement (même `eventId`) → vérifier qu'**aucun doublon** de notification n'est créé.
4. **Saga & Circuit Breaker** :
   - Déclencher un virement vers un compte inexistant/suspendu → vérifier la compensation automatique sur le compte source.
   - Arrêter temporairement `customer-service` lors d'une ouverture de compte → vérifier le déclenchement du Circuit Breaker (`503 Service Unavailable`).

---

## 10. Captures d'Écran

- **Architecture Hexagonale** : [`screens/ports&adapters.webp`](screens/ports&adapters.webp)
- **Keycloak — Realm `banking` & Clients OpenID Connect** : [`screens/keycloak.png`](screens/keycloak.png)

---

## 11. Stack Technique

- **Langage & Frameworks** : Java 25, Maven, Spring Boot 4.1.1, Spring Cloud 2025.1.2 (Gateway, Eureka, Config, OpenFeign).
- **Sécurité** : Keycloak 26.8.4, Spring Security, OAuth 2.0 Resource Server (JWT), OAuth 2.0 Client Credentials, OpenID Connect.
- **IA & Outils** : Spring AI 2.0.1, Model Context Protocol (MCP Server & Client sur Streamable HTTP).
- **Messagerie & Temps réel** : Apache Kafka 4.0 (KRaft), Spring Kafka, Kafka UI.
- **Persistance & Performance** : PostgreSQL 17, Spring Data JPA, Flyway, Spring Cache (Caffeine), Java Virtual Threads.
- **Résilience & Qualité** : Resilience4j (Circuit Breaker), Spring AOP (`@Idempotent`), SpringDoc OpenAPI 3 / Swagger UI, JUnit 5, Mockito, Thymeleaf, Mailpit, Docker Compose.
