# Audit de Conception et Stratégie de Refonte - Projet BadWallet V2

Ce document présente une description détaillée de la structure actuelle du projet, un audit technique mettant en évidence les violations des principes de génie logiciel, ainsi qu'une feuille de route pour une refonte complète respectant les principes **SOLID**, le **Clean Code** et les **Design Patterns**.

---

## 1. Description du Projet et de son Architecture Actuelle

Le projet **BadWallet V2** est une application financière de portefeuille électronique composée de deux microservices Spring Boot :

1. **`badwallet-api` (Port 8080)** : Le cœur du système. Il gère :
   - Les utilisateurs (`User`) et leurs portefeuilles (`Wallet`).
   - L'historique des transactions géré via un principe d'**Event Sourcing** (`WalletEvent` stockés dans PostgreSQL).
   - Un cache de projection de solde dans **Redis** pour optimiser le calcul du solde par rejeu d'événements.
   - Un journal d'audit des appels d'API tiers stocké dans **MongoDB** (`TransactionLog`).
   - L'intégration de services tiers : **Stripe** (dépôts par carte), **Twilio** (notifications SMS) et **Minio** (stockage S3 local des photos de profil).
   - Un contrôleur de proxy (`ExternalProxyController`) pour faire le lien avec le service de paiement externe.

2. **`payment-service` (Port 8081)** : Un service simulant des entités de facturation externes (comme l'institut **ISM** ou l'électricien **WOYAFAL**) :
   - Gère le cycle de vie des factures (`FactureISM`, `FactureWOYAFAL`).
   - Gère l'encaissement des factures et l'archivage dans PostgreSQL.
   - Notifie le portefeuille en cas de factures impayées via un **Webhook** callback vers le proxy du portefeuille.

---

## 2. Audit Technique : Code Smells & Violations Architecturales

Actuellement, le projet présente une architecture fortement couplée et non-SOLID (volontairement structurée comme un cas d'école). Les principaux problèmes identifiés sont :

### 2.1. Violations des Principes SOLID

*   **S - Single Responsibility Principle (Principe de Responsabilité Unique)** :
    *   `WalletManagerService.java` est une **God Class** (classe omnisciente). Elle a de multiples raisons de changer : modification de la logique métier des portefeuilles, changement de configuration ou de version du SDK Stripe, migration du fournisseur SMS (ex. Twilio vers Infobip), modification de la configuration du bucket S3 (Minio), ou modification de la structure de cache Redis.
    *   `PaymentController.java` s'occupe à la fois d'exposer les APIs REST, de gérer les requêtes de base de données (Spring Data JPA) et d'effectuer des appels HTTP synchrones via `RestTemplate`.
*   **O - Open/Closed Principle (Principe Ouvert/Fermé)** :
    *   L'ajout d'une nouvelle méthode de dépôt (ex. PayPal, Crypto, Orange Money) nécessite de modifier directement le corps de la méthode `processDeposit` dans `WalletManagerService` avec des blocs `if/else` ou `switch` imbriqués.
    *   L'ajout d'un nouveau type de facture dans le service de paiement (ex. RAPIDO) nécessite la création de nouvelles entités, de nouveaux repositories et de nouveaux embranchements dans `PaymentController.java` plutôt que d'utiliser le polymorphisme.
*   **L - Liskov Substitution Principle (Principe de Substitution de Liskov)** :
    *   Le code utilise des types concrets (`FactureISM`, `FactureWOYAFAL`) au lieu d'une interface ou d'une classe de base abstraite `Facture`. On ne peut pas substituer un type de facture par un autre sans casser le code client.
*   **I - Interface Segregation Principle (Principe de Ségrégation des Interfaces)** :
    *   Il n'y a pas d'interfaces métier définies. Les contrôleurs dépendent directement de l'implémentation concrète `WalletManagerService`, les exposant à des méthodes dont ils n'ont pas besoin (ex. le téléversement de fichier S3 exposé au contrôleur de transactions).
*   **D - Dependency Inversion Principle (Principe d'Inversion des Dépendances)** :
    *   `WalletManagerService` dépend directement de classes concrètes d'infrastructure comme `MinioClient`, `Stripe`, `Twilio` et `RedisTemplate`. Il n'y a aucune couche d'abstraction (interfaces), ce qui rend le code impossible à tester unitairement sans mocks d'infrastructure lourds ou conteneurs Docker actifs.

### 2.2. Clean Code Smells & Problèmes d'Infrastructure

*   **Couplage Temporel / Appels Synchrones** : Les appels entre `badwallet-api` et `payment-service` (notamment lors du paiement de factures ou des webhooks) sont synchrones via `RestTemplate`. Si l'un des deux services ralentit ou tombe, toute la chaîne transactionnelle échoue.
*   **Mélange des Responsabilités (Transactional vs Audit)** : Les transactions métiers et l'écriture des logs d'audit MongoDB/Redis sont exécutées dans le même bloc transactionnel `@Transactional`. Un échec d'écriture dans MongoDB peut faire échouer un transfert d'argent PostgreSQL, ce qui nuit à la robustesse.
*   **Duplication de code** : La gestion des factures ISM et WOYAFAL dans `PaymentController` (méthodes `payFactures`, `lookupFactures`) contient quasiment la même logique dupliquée.

---

## 3. Stratégie de Refonte Proposée

Pour corriger ces défauts, nous proposons une refonte basée sur une **Architecture Hexagonale (Ports & Adapters)** et des Design Patterns classiques.

```mermaid
graph TD
    subgraph Domaine Métier (Core)
        Wallet[Wallet Aggregate]
        Transaction[Transaction Entity]
        WalletService[WalletService Interface]
    end

    subgraph Ports (Interfaces)
        SmsPort[SmsPort]
        PaymentPort[PaymentGatewayPort]
        StoragePort[FileStoragePort]
        CachePort[BalanceCachePort]
    end

    subgraph Adaptateurs (Infrastructure)
        TwilioAdapter[TwilioSmsAdapter] --> SmsPort
        StripeAdapter[StripePaymentAdapter] --> PaymentPort
        PayPalAdapter[PayPalPaymentAdapter] --> PaymentPort
        MinioAdapter[MinioStorageAdapter] --> StoragePort
        RedisAdapter[RedisCacheAdapter] --> CachePort
    end

    WalletService --> Ports
    WalletService --> Wallet
```

### 3.1. Étape 1 : Ségrégation et Inversion des Dépendances (SOLID)

1.  **Créer des Ports (Interfaces) pour l'Infrastructure** :
    *   `SmsSenderPort` : interface contenant `void sendSms(String to, String message)`.
    *   `PaymentGatewayPort` : interface contenant `PaymentResult charge(BigDecimal amount, String currency, String token)`.
    *   `FileStoragePort` : interface contenant `String uploadFile(String bucket, String filename, byte[] content)`.
    *   `BalanceCachePort` : interface pour la gestion du cache Redis.
2.  **Créer des Adaptateurs Concrets** :
    *   Déplacer le code Twilio dans `TwilioSmsAdapter implements SmsSenderPort`.
    *   Déplacer le code Stripe dans `StripePaymentAdapter implements PaymentGatewayPort`.
    *   Déplacer le code Minio dans `MinioStorageAdapter implements FileStoragePort`.
3.  **Injecter les Ports** dans `WalletManagerService` au lieu des implémentations concrètes.

### 3.2. Étape 2 : Design Patterns à Mettre en Œuvre

*   **Design Pattern Strategy & Factory (Paiement)** :
    *   Définir une interface `PaymentStrategy` pour les modes de dépôt (Credit Card, PayPal, Crypto).
    *   Implémenter `CreditCardPaymentStrategy`, `PayPalPaymentStrategy`, etc.
    *   Créer une classe `PaymentStrategyFactory` pour retourner la bonne stratégie en fonction du `paymentMethod` de la requête. Cela évite le `switch/case` de `processDeposit`.
*   **Design Pattern Observer / Event-Driven (Notifications)** :
    *   Au lieu d'appeler `sendSms` directement dans les cas de réussite (dépôt, transfert, retrait), publier un événement Spring (ex. `TransactionCompletedEvent`).
    *   Créer un écouteur d'événements asynchrone (`@EventListener` / `@Async`) `NotificationListener` qui capte cet événement et appelle l'adaptateur SMS. Cela découple le thread transactionnel de l'envoi de SMS.
*   **Design Pattern Template Method ou Polymorphisme (Factures)** :
    *   Dans `payment-service`, créer une classe de base abstraite `Facture` ou une interface `Invoice`.
    *   Faire hériter `FactureISM` et `FactureWOYAFAL` de cette classe commune.
    *   Utiliser une seule classe de service générique `FactureService<T extends Facture>` pour éviter la duplication de code.
*   **Pattern CQRS (Command Query Responsibility Segregation)** :
    *   Séparer les opérations d'écriture de solde (Commands) et la lecture / rejeu d'événements pour le calcul du solde (Queries) dans des services distincts.

### 3.3. Étape 3 : Améliorations de l'Architecture Microservices

*   **Utilisation de Spring Cloud OpenFeign** :
    *   Remplacer les instanciations manuelles de `RestTemplate` dans `ExternalProxyController` par des interfaces Feign annotées (ex. `@FeignClient(name = "payment-service")`), rendant le code de communication propre et facilement configurable.
*   **Mise en place d'un Bus de Messages Asynchrone (ex. RabbitMQ ou Kafka)** :
    *   Remplacer l'appel de webhook synchrone entre `payment-service` et `badwallet-api` par l'envoi d'un message asynchrone sur une queue de messages (ex: queue `wallet-notifications`). Le service de portefeuille consommera les messages au rythme voulu sans risquer de surcharger ou de planter le serveur principal.
