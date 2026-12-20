# Banking App — plateforme bancaire en microservices

Projet Java/Spring Boot organisé en services autonomes pour gérer les clients, les comptes et les transactions bancaires. Les services communiquent par REST pour les opérations synchrones et par Kafka pour les événements asynchrones.

## Architecture générale

```mermaid
flowchart LR
    Client --> Gateway["API Gateway"]
    Gateway --> Customer["Customer Service"]
    Gateway --> Account["Account Service"]
    Gateway --> Transaction["Transaction Service"]
    Gateway --> Chatbot["Chatbot Service"]

    Transaction -->|"REST : dépôts / retraits"| Account
    Account -->|"REST : vérification du client"| Customer
    Account -->|"AccountOpenedEvent"| Kafka[("Kafka<br/>account-events")]
    Kafka --> Notification["Notification Service"]
    Notification --> Mail["SMTP / Mailpit"]

    Gateway -. découverte .-> Eureka["Discovery Service (Eureka)"]
    Account -. configuration .-> Config["Config Service"]
    Customer -. configuration .-> Config
    Transaction -. configuration .-> Config
    Notification -. configuration .-> Config
```

Le **Config Service** charge les configurations depuis le dépôt Git défini dans `config-service/src/main/resources/application.yaml`. **Eureka** assure la découverte des services. Les services métier possèdent leurs propres modules Maven et leurs propres modèles de persistance ; PostgreSQL est configuré séparément pour les clients, les comptes et les transactions.

| Service | Responsabilité |
|---|---|
| `gateway-service` | Point d’entrée HTTP de la plateforme et routage vers les services. |
| `discovery-service` | Registre Eureka pour la découverte des services. |
| `config-service` | Distribution de la configuration centralisée. |
| `customer-service` | Gestion du domaine client et accès à ses données. |
| `account-service` | Ouverture et gestion des comptes, soldes et statuts. |
| `transaction-service` | Dépôts, retraits, virements et historique des transactions. |
| `notification-service` | Écoute des événements de compte et envoi des courriels. |
| `chatboot-service` | Service de chatbot basé sur Spring AI. |

## Domain-Driven Design (DDD)

Les services métier isolent leurs domaines et leurs règles plutôt que de partager un modèle de données unique. Les contextes principaux sont **Client**, **Compte**, **Transaction** et **Notification**. Chaque service expose ses propres cas d’utilisation et adapte les échanges inter-services à son contexte.

Dans `account-service`, le domaine comprend notamment `Account`, `AccountId`, les types et statuts de compte, ainsi que des exceptions métier. L’entité `Account` applique les règles telles que l’interdiction d’un retrait supérieur au solde ou la fermeture d’un compte dont le solde n’est pas nul. `AccountService` orchestre les cas d’utilisation ; les détails de stockage, de transport HTTP et de publication d’événements restent à l’extérieur du domaine.

## Architecture hexagonale (ports et adaptateurs)

Les services métier suivent une organisation en couches qui reprend les principes de l’architecture hexagonale : le domaine et les cas d’utilisation dépendent d’interfaces (ports), tandis que les technologies externes sont branchées sous forme d’adaptateurs.

![Diagramme de l’architecture hexagonale — ports et adaptateurs](<screens/ports&adapters.webp>)

Dans `account-service` :

- **Domaine** — `domain/model`, `domain/event` et `domain/exception` portent les concepts et règles métier.
- **Ports entrants** — `AccountUseCase` définit les cas d’utilisation proposés à l’application.
- **Ports sortants** — `AccountRepositoryPort`, `CustomerVerificationPort` et `AccountEventPublisherPort` décrivent les dépendances requises par ces cas d’utilisation.
- **Adaptateurs entrants** — `AccountController` (REST) et `AccountMcpAdapter` traduisent les requêtes vers les ports entrants.
- **Adaptateurs sortants** — `AccountPersistenceAdapter`, `CustomerRestAdapter` et `KafkaAccountEventPublisher` relient l’application à PostgreSQL, au service client et à Kafka.

`customer-service`, `transaction-service` et `notification-service` reprennent également cette séparation entre domaine, application et infrastructure, avec des conventions de packages propres à chaque module.

## Patterns et flux importants

### Saga avec compensation pour un virement

Le flux Saga est implémenté dans `transaction-service`, dans `TransactionService.transfer` — et non dans `notification-service`. Un virement débite d’abord le compte source, puis crédite le compte destinataire. Si le crédit échoue après le débit, le service tente une **compensation** en recréditant le compte source. La transaction est ensuite enregistrée comme terminée ou échouée. Si la compensation échoue elle aussi, l’échec est signalé comme critique et nécessite une réconciliation manuelle.

### Événements asynchrones et notification

Lorsqu’un compte est ouvert, `account-service` publie un `AccountOpenedEvent` sur le topic Kafka `account-events`. `notification-service` consomme cet événement dans le groupe `notification-group`, appelle son cas d’utilisation de notification et envoie un courriel via son adaptateur SMTP (Mailpit en environnement local). Ce flux est **event-driven** et découple l’envoi de courriels de la réponse HTTP d’ouverture du compte ; à lui seul, il ne constitue pas une Saga.

### Circuit breaker

Les appels inter-services sont protégés par Resilience4j :

- `account-service` applique un circuit breaker nommé `customer-service` à l’appel vers `customer-service`. Son fallback journalise l’indisponibilité et la convertit en `CustomerServiceUnavailableException`.
- `transaction-service` applique un circuit breaker nommé `account-service` aux opérations de dépôt et de retrait à distance. Le fallback conserve les erreurs métier reconnues et transforme les autres erreurs en indisponibilité du service compte.

Les seuils et délais du circuit breaker dépendent de la configuration Spring chargée par le Config Service.

## Technologies

- Java 25, Maven et Spring Boot 4.1.1 ; Spring Cloud 2025.1.2.
- Spring Web, Spring Data JPA, PostgreSQL et Flyway pour les APIs et la persistance.
- Spring Cloud Gateway, Eureka et Spring Cloud Config pour le routage, la découverte et la configuration.
- Apache Kafka pour la messagerie événementielle.
- Resilience4j pour les circuit breakers ; Spring AI pour le chatbot.
- Docker Compose pour les dépendances locales : PostgreSQL, Kafka, Kafka UI et Mailpit.

## Démarrage local

Prérequis : Java 25, Maven et Docker avec Docker Compose.

```bash
# Démarrer les dépendances locales (bases, Kafka, interface Kafka UI et Mailpit)
docker compose up -d

# Compiler et tester les modules Maven
mvn clean verify
```

Le fichier Compose démarre les **dépendances d’infrastructure**, pas les applications Spring. Les services applicatifs se lancent séparément. La configuration par défaut des applications importe le Config Service à `http://localhost:9999` ; celui-ci doit pouvoir cloner le dépôt Git de configuration indiqué dans son fichier `application.yaml`. Mailpit expose son interface web sur [http://localhost:8025](http://localhost:8025), Kafka UI sur [http://localhost:8090](http://localhost:8090) et pgAdmin sur [http://localhost:5050](http://localhost:5050).
