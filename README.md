# Project-Ebanking-Architecture-Microservices

Application e-banking en architecture micro-services (Spring Boot 4.1, Spring Cloud, Java 25).

## Services

| Service | Port | Rôle |
|---|---|---|
| `discovery-service` | 8761 | Annuaire Eureka |
| `gateway-service` | 8888 | Point d'entrée unique (Spring Cloud Gateway) |
| `customer-service` | 8056 | Gestion des clients |
| `ebank-service` | 8057 | Gestion des comptes bancaires |
| `ai-agent` | 8060 | Chatbot Spring AI, bots Telegram et Discord |
| `credit-service` | 8058 | Demandes de crédit, liaison Telegram, outils MCP du bot |
| `notification-service` | 8059 | Notifications des décisions |
| `ebank-frontend` | 4200 | Application Angular |

Le **schéma d'architecture**, le **lancement complet** et les **scénarios de démonstration** sont au début de la partie 4.

Chaque service est un projet Maven indépendant, lancé avec :

```powershell
cd customer-service
./mvnw spring-boot:run
```

---

# Partie 1 : micro-services

## Étape 1 : customer-service et ebank-service

### customer-service (`http://localhost:8056`)

Entité `Customer` (`id`, `name`, `email`), trois clients créés au démarrage.

| Méthode | URL | Description |
|---|---|---|
| GET | `/customers` | Liste des clients |
| GET | `/customers/{id}` | Un client (404 s'il n'existe pas) |
| POST | `/customers` | Création d'un client |

Swagger-UI : `http://localhost:8056/swagger-ui/index.html`

![Swagger-UI de customer-service](docs/images/customer-swagger.png)

![Liste des clients](docs/images/customer-list.png)

### ebank-service (`http://localhost:8057`)

Entité `BankAccount` (`accountId` UUID, `balance`, `createdAt`, `currency`, `type`, `customerId`).
`type` vaut `CURRENT_ACCOUNT` ou `SAVINGS_ACCOUNT`. Deux comptes sont créés au démarrage pour
chacun des clients 1, 2 et 3.

| Méthode | URL | Description |
|---|---|---|
| GET | `/accounts` | Liste des comptes |
| GET | `/accounts/{id}` | Un compte (404 s'il n'existe pas) |
| GET | `/customers/{customerId}/accounts` | Comptes d'un client |
| POST | `/accounts` | Création d'un compte |

Swagger-UI : `http://localhost:8057/swagger-ui/index.html`

![Swagger-UI de ebank-service](docs/images/ebank-swagger.png)

![Liste des comptes](docs/images/ebank-accounts.png)

## Étape 2 : communication avec OpenFeign

`ebank-service` appelle `customer-service` grâce à un client déclaratif OpenFeign
([`CustomerRestClient`](ebank-service/src/main/java/org/aichazeroual/ebankservice/clients/CustomerRestClient.java)).
Chaque compte renvoyé par `ebank-service` contient maintenant le champ `customer`
(`@Transient`, jamais stocké en base) récupéré auprès de `customer-service`.

- Dépendance : `spring-cloud-starter-openfeign` (Spring Cloud `2025.1.3`) et `@EnableFeignClients`.
- URL du client : propriété `customer-service.url=http://localhost:8056` (remplacée à l'étape 4 par
  le nom du service, résolu via Eureka).
- `GET /accounts` fait un appel à `customer-service` par client distinct.
- Si le client n'existe pas (404 côté `customer-service`), le compte est renvoyé avec `"customer": null`.

Exemple : `GET http://localhost:8057/customers/2/accounts`

![Comptes d'un client avec ses informations](docs/images/feign-customer-accounts.png)

## Étape 3 : tolérance aux pannes avec Resilience4J

Les appels Feign passent par un **circuit breaker** Resilience4J
(`spring-cloud-starter-circuitbreaker-resilience4j`, `spring.cloud.openfeign.circuitbreaker.enabled=true`).
Si `customer-service` est arrêté, `ebank-service` continue de répondre : le client est remplacé par
`{"name": "Not available", "email": "Not available"}` grâce au
[`CustomerRestClientFallbackFactory`](ebank-service/src/main/java/org/aichazeroual/ebankservice/clients/CustomerRestClientFallbackFactory.java).

Configuration (`application.properties`) : fenêtre de 4 appels, circuit ouvert si 50 % d'échecs
(après au moins 2 appels), 15 s avant de retenter (état half-open), 2 appels de test.

Un **404** de `customer-service` (client inconnu) n'est pas une panne : il est ignoré par le circuit
breaker et donne `"customer": null`.

Scénario testé :
1. les deux services tournent : les comptes contiennent le vrai client ;
2. on arrête `customer-service` : les réponses contiennent `Not available`, et après quelques échecs
   le circuit s'ouvre (`CallNotPermittedException` dans les logs d'`ebank-service`) ;
3. on relance `customer-service` et on attend 15 s : le circuit se referme et les vrais clients reviennent.

Réponse de `GET http://localhost:8057/customers/2/accounts` avec `customer-service` arrêté :

![Réponse de repli avec customer-service arrêté](docs/images/circuit-breaker-fallback.png)

## Étape 4 : discovery-service (Eureka)

[`discovery-service`](discovery-service) est un serveur Eureka (`@EnableEurekaServer`, port 8761).
`customer-service` et `ebank-service` s'y enregistrent au démarrage
(`eureka.client.service-url.defaultZone=http://localhost:8761/eureka`).

Le client Feign n'utilise plus d'URL : `@FeignClient(name = "customer-service")` est résolu
par l'annuaire (la propriété `customer-service.url` a été supprimée).

**Ordre de démarrage :** `discovery-service`, puis `customer-service` et `ebank-service`.
Après le démarrage, il faut attendre environ 30 s pour que l'annuaire soit propagé aux clients.

Dashboard : `http://localhost:8761`

![Dashboard Eureka](docs/images/eureka-dashboard.png)

## Étape 5 : gateway-service

[`gateway-service`](gateway-service) (Spring Cloud Gateway, port 8888) est le point d'entrée unique.
Il s'enregistre dans Eureka et route les requêtes vers les services avec `lb://nom-du-service`
(routes dans [`application.yml`](gateway-service/src/main/resources/application.yml)) :

| Requête sur `http://localhost:8888` | Service appelé |
|---|---|
| `/customers/{id}/accounts` | `ebank-service` |
| `/customers/**` | `customer-service` |
| `/accounts/**` | `ebank-service` |

La route `/customers/*/accounts` est déclarée en premier : l'ordre compte, sinon `customer-service`
recevrait aussi cette requête.

**Ordre de démarrage :** `discovery-service`, puis `customer-service`, `ebank-service` et `gateway-service`.

Exemple : `GET http://localhost:8888/customers/2/accounts`

![Requête passant par la gateway](docs/images/gateway-customer-accounts.png)

## Étape 6 : tests avec Swagger-UI

Chaque service expose sa documentation interactive (« Try it out ») :

- `http://localhost:8056/swagger-ui/index.html` (customer-service)
- `http://localhost:8057/swagger-ui/index.html` (ebank-service)

`GET /customers/{id}` avec `id = 1` sur customer-service :

![Test Swagger de customer-service](docs/images/swagger-test-customer.png)

`GET /customers/{customerId}/accounts` avec `customerId = 2` sur ebank-service
(les comptes contiennent le client récupéré par OpenFeign) :

![Test Swagger de ebank-service](docs/images/swagger-test-accounts.png)

---

# Partie 2 : agent IA et MCP

## Étape 1 : customer-service exposé via MCP

`customer-service` est maintenant aussi un **serveur MCP** (Spring AI `2.1.0`,
`spring-ai-starter-mcp-server-webmvc`, transport Streamable HTTP) : les fonctionnalités du service
deviennent des outils qu'un agent IA peut appeler.

- Endpoint MCP : `http://localhost:8056/mcp`
- Outils ([`CustomerTools`](customer-service/src/main/java/org/aichazeroual/customerservice/mcp/CustomerTools.java)) :

| Outil | Description |
|---|---|
| `getAllCustomers` | Liste des clients |
| `getCustomerById` | Un client par son id |
| `createCustomer` | Création d'un client (nom, email) |

L'API REST et Swagger-UI continuent de fonctionner à l'identique.

Test avec un client MCP minimal (`initialize`, `tools/list`, `tools/call`) :

```
server: {"name":"customer-mcp-server","version":"1.0.0"} protocol: 2025-06-18
tools: getCustomerById, getAllCustomers, createCustomer
call getCustomerById({"id":2}) -> {"id":2,"name":"Mohamed","email":"Mohamed@gmail.com"}
call createCustomer({"name":"Test MCP","email":"mcp@test.com"}) -> {"id":4,"name":"Test MCP","email":"mcp@test.com"}
```

## Étape 2 : ebank-service exposé via MCP

`ebank-service` devient lui aussi un serveur MCP (même configuration que `customer-service`,
endpoint `http://localhost:8057/mcp`). Les outils
([`BankAccountTools`](ebank-service/src/main/java/org/aichazeroual/ebankservice/mcp/BankAccountTools.java))
renvoient les comptes avec leur client, récupéré par OpenFeign :

| Outil | Description |
|---|---|
| `getAllAccounts` | Liste des comptes |
| `getAccountById` | Un compte par son id (UUID) |
| `getAccountsByCustomerId` | Comptes d'un client |
| `createAccount` | Ouverture d'un compte (solde, devise, type, id du client) |

Test avec le même client MCP minimal (les trois services doivent tourner : `discovery-service`,
`customer-service`, `ebank-service`) :

```
server: {"name":"ebank-mcp-server","version":"1.0.0"} protocol: 2025-06-18
tools: getAllAccounts, getAccountsByCustomerId, getAccountById, createAccount
call getAccountsByCustomerId({"customerId":2}) -> [{"accountId":"4503b0f5-...","balance":7018.54,"currency":"MAD","type":"CURRENT_ACCOUNT","customerId":2,"customer":{"id":2,"name":"Mohamed",...}}, ...]
call createAccount({"balance":2500,"currency":"MAD","type":"SAVINGS_ACCOUNT","customerId":3}) -> {"accountId":"cf050e9f-...","balance":2500,"customerId":3,"customer":{"id":3,"name":"Imane",...}}
```

## Étape 3 : l'agent IA (`ai-agent`)

[`ai-agent`](ai-agent) (port 8060) est un chatbot basé sur **Spring AI** et le modèle **Gemini**
(`spring-ai-starter-model-google-genai`, modèle `gemini-3.5-flash-lite`).
Le [`AiAgent`](ai-agent/src/main/java/org/aichazeroual/aiagent/AiAgent.java) est un `ChatClient` avec un
prompt système d'assistant e-banking. Il est relié aux micro-services par MCP (étape 4).

| Méthode | URL | Description |
|---|---|---|
| GET | `/chat?question=...` | Pose une question à l'agent |

**Clé API :** elle n'est jamais dans le code ni dans git. Copier
[`ai-agent/secrets.properties.example`](ai-agent/secrets.properties.example) en
`ai-agent/secrets.properties` (ignoré par git) et y mettre sa clé Gemini
(créée sur https://aistudio.google.com/apikey) :

```
spring.ai.google.genai.api-key=...
```

Test : `GET http://localhost:8060/chat?question=Bonjour, qui es-tu ?`

```
Bonjour ! Je suis l'assistant virtuel de votre application e-banking.
Je suis là pour vous aider à répondre à vos questions concernant les clients et les comptes bancaires.
```

## Étape 4 : le chatbot connecté aux micro-services par MCP

`ai-agent` est aussi un **client MCP** (`spring-ai-starter-mcp-client`, transport Streamable HTTP).
Au démarrage il se connecte aux serveurs MCP de `customer-service` (`http://localhost:8056/mcp`) et
d'`ebank-service` (`http://localhost:8057/mcp`), découvre leurs 7 outils et les donne au `ChatClient`
([`AiAgent`](ai-agent/src/main/java/org/aichazeroual/aiagent/AiAgent.java)). Le modèle décide
lui-même quand les appeler : le chatbot répond avec les vraies données, il n'invente rien.

**Ordre de démarrage :** `discovery-service`, `customer-service`, `ebank-service` (attendre environ
30 s), puis `ai-agent`. Les serveurs MCP doivent tourner avant l'agent. La gateway n'est pas utilisée
par l'agent.

Test avec un client REST (`GET /chat?question=...`) :

| Question | Réponse de l'agent |
|---|---|
| Quels sont les clients de la banque ? | La liste des 3 clients (Aicha, Mohamed, Imane) avec id et email |
| Quels sont les comptes de Mohamed et leurs soldes ? | Son compte courant et son compte épargne avec les soldes réels |
| Ouvre un compte épargne de 3000 MAD pour Imane | Compte créé : il apparaît ensuite dans `GET /customers/3/accounts` d'ebank-service |
| Quels sont les comptes du client numéro 999 ? | « Le client numéro 999 n'existe pas » |

![Réponse du chatbot dans le navigateur](docs/images/chat-mcp-accounts.png)

## Étape 5 : chatbot Telegram

Le [`TelegramBot`](ai-agent/src/main/java/org/aichazeroual/aiagent/telegram/TelegramBot.java) relie un bot
Telegram à l'agent. Il interroge l'API Telegram en continu (*long polling*) : aucune URL publique ni
tunnel n'est nécessaire. Chaque message texte est transmis à l'agent, qui utilise les outils MCP des
micro-services, puis la réponse est renvoyée dans la conversation.

- Chaque conversation Telegram a sa propre **mémoire** (20 derniers messages) : on peut demander
  « Et les comptes du premier ? » après avoir listé les clients.
- `/start` affiche un message d'accueil ; les réponses longues sont découpées (limite Telegram).
- Le bot ne démarre que si `telegram.bot.token` est défini ; le token n'apparaît jamais dans les logs.

**Créer le bot :** sur Telegram, écrire à **@BotFather**, envoyer `/newbot`, choisir un nom puis un
username finissant par `bot`. BotFather renvoie le **token**, à ajouter dans `ai-agent/secrets.properties`
(ignoré par git, voir [`secrets.properties.example`](ai-agent/secrets.properties.example)) :

```
telegram.bot.token=...
```

Démarrer ensuite les services dans l'ordre habituel puis `ai-agent` : le log affiche
`Telegram bot started: @nom_du_bot`.

Test dans Telegram (le bot a répondu avec les vraies données, et a compris « le premier » grâce à la mémoire) :

![Conversation avec le bot Telegram](docs/images/telegram-test.png)

## Étape 6 : chatbot Discord

Le [`DiscordBot`](ai-agent/src/main/java/org/aichazeroual/aiagent/discord/DiscordBot.java) utilise la
bibliothèque [JDA](https://github.com/discord-jda/JDA) et la même logique que le bot Telegram : le message est
transmis à l'agent (outils MCP des micro-services), puis la réponse est renvoyée dans la conversation.

- Il répond aux **messages privés** et aux messages d'un salon qui le **mentionnent**
  (`@E-Bank Assistant quels sont les clients ?`) ; il ignore les autres messages et les autres bots.
  Dans ces deux cas Discord fournit le texte du message sans l'option privilégiée *Message Content Intent*.
- Une mémoire de conversation par salon et par utilisateur ; les réponses longues sont découpées
  (limite de 2000 caractères).
- Le bot ne démarre que si `discord.bot.token` est défini ; le token n'apparaît jamais dans les logs.

**Créer le bot :**
1. Sur https://discord.com/developers/applications, *New Application*.
2. Menu *Bot* > *Reset Token* : copier le **token** dans `ai-agent/secrets.properties`
   (ignoré par git, voir [`secrets.properties.example`](ai-agent/secrets.properties.example)), sur sa propre ligne :
   ```
   discord.bot.token=...
   ```
3. Menu *OAuth2* > *URL Generator* : scope `bot`, permissions *View Channels*, *Send Messages* et
   *Read Message History*. Ouvrir l'URL générée pour inviter le bot sur un serveur.

Le log affiche `Discord bot started: <nom du bot>` au démarrage de `ai-agent`.

Test en message privé :

![Conversation avec le bot Discord](docs/images/discord-test.png)

---

# Partie 3 : frontend Angular

## Étape 1 : projet Angular, Bootstrap et CORS

[`ebank-frontend`](ebank-frontend) est une application **Angular 22** (composants standalone) qui
appellera le backend à travers la gateway (`http://localhost:8888`) ; seul le chatbot appelle directement `ai-agent` (`http://localhost:8060`), qui n'est pas derrière la gateway.

- **Bootstrap 5 et Bootstrap Icons** sont installés avec npm et déclarés dans
  [`angular.json`](ebank-frontend/angular.json) (feuilles de style, et `bootstrap.bundle.min.js` pour le menu
  repliable de la navbar).
- **Navbar** ([`app.html`](ebank-frontend/src/app/app.html)) avec deux pages routées :
  `/accounts` (liste des comptes) et `/chatbot` (assistant), contenus à venir aux étapes suivantes.
- **CORS** : le navigateur bloque les appels de `http://localhost:4200` vers `http://localhost:8888` (autre
  origine). La gateway autorise donc cette origine
  ([`application.yml`](gateway-service/src/main/resources/application.yml), `globalcors`).
  Les services n'ont pas besoin de CORS : le navigateur ne les appelle jamais directement.

Lancer le frontend (le backend doit tourner pour les prochaines étapes) :

```powershell
cd ebank-frontend
npm install
npm start
```

L'application est servie sur `http://localhost:4200`.

![Navbar et page Accounts](docs/images/angular-navbar.png)

## Étape 2 : la page Accounts (appel du backend, erreurs, spinner)

La page `/accounts` affiche les comptes renvoyés par `GET http://localhost:8888/accounts`
(comptes avec leur client). Tous les appels passent par la gateway ; son URL est dans
[`config.ts`](ebank-frontend/src/app/config.ts).

- **Modèles** : [`Account` et `Customer`](ebank-frontend/src/app/model/account.model.ts) reprennent le JSON
  d'`ebank-service` (`customer` vaut `null` si le client est inconnu) ;
  [`DataState`](ebank-frontend/src/app/model/data-state.model.ts) représente le résultat d'un appel :
  les données (`LOADED`) ou le message à afficher (`ERROR`).
- **Gestion des erreurs** : [`AccountsService`](ebank-frontend/src/app/services/accounts.service.ts) transforme
  toute erreur HTTP en état `ERROR` avec `catchError` ; la page affiche une alerte (serveur injoignable, ou
  code d'erreur renvoyé).
- **Spinner par intercepteur** : le
  [`loadingInterceptor`](ebank-frontend/src/app/interceptors/loading.interceptor.ts) signale au
  [`LoadingService`](ebank-frontend/src/app/services/loading.service.ts) chaque requête HTTP en cours (réussie,
  en erreur ou annulée) ; la page affiche un spinner tant qu'il y en a au moins une. Un intercepteur évite de
  répéter ce code dans chaque composant.
- Le bouton **Refresh** recharge la liste.

Tests : `npm test` (7 tests : table, spinner, erreurs réseau et serveur, bouton Refresh).

Page avec le backend démarré (donc le CORS fonctionne dans un vrai navigateur) :

![Page Accounts](docs/images/angular-accounts.png)

Page avec la gateway arrêtée :

![Erreur : serveur injoignable](docs/images/angular-accounts-error.png)

## Étape 3 : l'interface du chatbot avec affichage Markdown

La page `/chatbot` est une interface de chat qui appelle l'agent (`GET http://localhost:8060/chat`).

- [`ChatService`](ebank-frontend/src/app/services/chat.service.ts) envoie la question et un `conversationId`
  (généré une fois par conversation, `crypto.randomUUID()`) : l'agent se souvient des questions précédentes
  (« Et ceux d'Imane ? »). La réponse est du texte, donc la requête utilise `responseType: 'text'`.
  Les erreurs deviennent un message d'erreur dans la conversation (agent arrêté, erreur du serveur).
- [`Chatbot`](ebank-frontend/src/app/chatbot/chatbot.html) : bulles de conversation Bootstrap, champ de saisie
  (formulaire avec `ngModel`), « The assistant is thinking... » pendant l'attente (même `LoadingService` que
  la page Accounts), bouton *New conversation* qui change de `conversationId`.
- **Markdown** : les réponses sont affichées avec [`ngx-markdown`](https://github.com/jfcere/ngx-markdown)
  (`<markdown [data]="...">`, listes, gras, tableaux, code). Les formules mathématiques ne sont pas utilisées :
  leur dépendance optionnelle `marked-katex-extension` est exclue dans
  [`angular.json`](ebank-frontend/angular.json) (`externalDependencies`), sinon `ng serve` échoue.

Côté `ai-agent` :
- **CORS** ([`CorsConfig`](ai-agent/src/main/java/org/aichazeroual/aiagent/web/CorsConfig.java)) : l'origine
  `http://localhost:4200` est autorisée sur `/chat`.
- `GET /chat` accepte un paramètre optionnel `conversationId` ; la réponse est en **Markdown**.
  Les bots Telegram et Discord demandent du **texte brut** (`AiAgent.Format.PLAIN_TEXT`), car ces applications
  affichent les symboles Markdown tels quels.

Tests : `npm test` (11 tests, dont 5 pour le chat : envoi avec `conversationId`, rendu Markdown, même
conversation pour la question suivante, erreur, question vide).

Conversation de test (liste en gras, puis un tableau ; l'agent a compris « ceux d'Imane » grâce à la mémoire) :

![Chatbot Angular](docs/images/angular-chatbot.png)

## Étape 4 : streaming de la réponse

Au lieu d'attendre la réponse complète, le texte s'affiche **au fur et à mesure** que le modèle l'écrit.

**Côté `ai-agent`** :
- [`AiAgent.streamAgent`](ai-agent/src/main/java/org/aichazeroual/aiagent/AiAgent.java) utilise
  `chatClient.prompt()...stream().content()` : un `Flux<String>` qui émet les morceaux de réponse
  (les outils MCP et la mémoire de conversation fonctionnent aussi en mode flux).
- [`GET /chat/stream?question=...&conversationId=...`](ai-agent/src/main/java/org/aichazeroual/aiagent/web/ChatRestController.java)
  renvoie du texte (`text/plain`, encodage chunked) : chaque morceau est écrit puis envoyé immédiatement avec un
  `ResponseBodyEmitter`. Un premier essai avec `StreamingResponseBody` gardait tout en mémoire jusqu'à la fin
  de la réponse ; mesuré avec un socket brut, les octets n'arrivaient qu'à la fin (5,9 s). Avec
  `ResponseBodyEmitter`, ils arrivent dès 1,3 s puis toutes les ~100 ms.
- `/chat` (réponse complète) reste disponible pour les clients REST ; le CORS couvre `/chat/**`.

**Côté Angular** :
- [`provideHttpClient(withFetch())`](ebank-frontend/src/app/app.config.ts) : avec l'API `fetch`, le navigateur
  livre la réponse pendant qu'elle est encore reçue.
- [`ChatService.stream`](ebank-frontend/src/app/services/chat.service.ts) demande les événements de progression
  (`observe: 'events'`, `reportProgress: true`) : à chaque morceau, Angular fournit `partialText`, le texte reçu
  jusqu'ici, qui remplace le précédent.
- [`Chatbot`](ebank-frontend/src/app/chatbot/chatbot.ts) : la bulle de la réponse est créée vide (« The assistant
  is thinking... »), puis son texte grandit et est rendu en Markdown à chaque morceau. Le champ de saisie reste
  désactivé jusqu'à la fin ; si le flux échoue, le texte déjà reçu est conservé et l'erreur est ajoutée ; une
  réponse vide est signalée.

Tests : `npm test` (14 tests : « thinking » jusqu'au premier morceau, affichage progressif puis Markdown final,
conversation conservée, erreur réseau, erreur au milieu du flux, réponse vide, question vide, nouvelle conversation).

Vérification réelle dans Chrome : la longueur du texte affiché passe par 14 valeurs successives
(50, 153, 505, 632... jusqu'à 2346 caractères). Capture prise en plein milieu de la réponse :

![Réponse du chatbot en cours de streaming](docs/images/angular-chatbot-streaming.png)

---

# Partie 4 : demandes de crédit sécurisées (Kafka, Keycloak, Telegram via MCP)

## Architecture

```mermaid
flowchart LR
    client(["Client / Conseiller<br/>navigateur"])
    tg(["Client<br/>Telegram"])

    web["ebank-frontend<br/>Angular :4200"]
    kc["Keycloak :8180<br/>realm ebank"]
    gw["gateway-service<br/>:8888"]
    bot["ai-agent :8060<br/>bot Telegram + client MCP"]
    credit["credit-service :8058<br/>API REST + serveur MCP<br/>base + table outbox"]
    notif["notification-service :8059<br/>base propre"]

    subgraph kafka["Kafka :9092"]
        created[["credit.request.created"]]
        decided[["credit.request.decided"]]
    end

    client --> web
    web -- "1. connexion OIDC + PKCE" --> kc
    web -- "2. REST + jeton" --> gw
    gw -- "/credit-requests, /telegram-link" --> credit
    gw -- "/notifications" --> notif

    tg -- "messages" --> bot
    bot -- "jeton du compte de service (BOT)" --> kc
    bot -- "appels MCP + jeton BOT" --> credit

    credit -- "après commit (outbox), clé = référence" --> created
    credit -- "après la décision" --> decided
    decided -- "consomme, sans doublon (eventId)" --> notif

    credit -. "vérifie les jetons" .-> kc
    notif -. "vérifie les jetons" .-> kc
```

Tous les services s'enregistrent dans `discovery-service` (Eureka, 8761). `customer-service` et `ebank-service`
(parties 1 et 2) ne figurent pas sur le schéma : le parcours de crédit ne les utilise pas. L'agent IA s'en sert par MCP,
et ne démarre pas sans eux. L'agent n'est pas derrière la gateway. Le topic `credit.request.created` n'a pas encore de
consommateur ; seul `credit.request.decided` est lu, par `notification-service`.

### Les deux parcours de dépôt

```mermaid
sequenceDiagram
    actor C as Client
    participant A as Angular
    participant K as Keycloak
    participant T as Bot (ai-agent)
    participant S as credit-service
    participant Q as Kafka
    participant N as notification-service

    C->>A: ouvre l'application
    A->>K: connexion (OIDC + PKCE)
    K-->>A: jeton avec le rôle CLIENT

    rect rgb(235, 244, 255)
    note over C,S: Parcours 1 : Angular
    C->>A: montant, durée, confirmation
    A->>S: POST /credit-requests (via la gateway, avec le jeton)
    S-->>A: référence, statut PENDING
    end

    rect rgb(236, 250, 240)
    note over C,S: Parcours 2 : Telegram via MCP
    A->>S: demande un code de liaison
    S-->>A: code à 6 chiffres (10 minutes, usage unique)
    C->>T: /lier code
    T->>K: client credentials
    K-->>T: jeton avec le rôle BOT
    T->>S: MCP linkTelegramAccount
    C->>T: /credit, montant, durée
    T-->>C: récapitulatif
    C->>T: oui (confirmation explicite)
    T->>S: MCP submitCreditRequest (identité issue de la liaison)
    S-->>T: référence, statut PENDING
    T-->>C: référence
    end

    S->>Q: credit.request.created (après commit)
    note over S: le conseiller accepte ou refuse avec un motif (Angular)
    S->>Q: credit.request.decided
    Q->>N: événement de décision
    A->>N: GET /notifications/mine
    N-->>A: notification
```

## Lancer l'application

### Prérequis

Java 25, Maven (ou les wrappers `mvnw`), Node.js avec npm, Docker Desktop démarré, Python 3 (pour les scripts de
scénarios). Pour le chatbot : une clé API Gemini, et un token de bot Telegram (Discord est facultatif).

### 1. Secrets (une seule fois)

```powershell
Copy-Item .env.example .env
Copy-Item ai-agent/secrets.properties.example ai-agent/secrets.properties
```

Remplir les deux fichiers (ignorés par git) : mot de passe administrateur Keycloak et secret du bot dans `.env` ; clé
Gemini et token Telegram dans `ai-agent/secrets.properties`. Le secret de `.env` est lu à l'import du realm : le
changer ensuite demande de recréer le conteneur Keycloak (`docker compose down` puis `up -d`).

### 2. Kafka et Keycloak

```powershell
docker compose up -d
docker compose ps
```

Attendre que les deux conteneurs soient `healthy`. Kafka écoute sur `localhost:9092` ; le conteneur `kafka-init` crée les
topics `credit.request.created` et `credit.request.decided` (clé des messages : la référence de la demande). Le realm
`ebank` est importé automatiquement.

### 3. Services, dans cet ordre (un terminal par service)

| Ordre | Dossier | Commande |
|---|---|---|
| 1 | `discovery-service` | `./mvnw spring-boot:run` |
| 2 | `gateway-service`, `customer-service`, `ebank-service`, `credit-service`, `notification-service` | `./mvnw spring-boot:run` |
| 3 | `ai-agent` (après `customer-service` et `ebank-service`) | `./mvnw spring-boot:run` |
| 4 | `ebank-frontend` | `npm install` puis `npm start` |

Attendre environ 30 secondes après le démarrage des services : la gateway doit les découvrir dans Eureka (sinon réponses
**503**). Application : `http://localhost:4200`.

### Comptes de démonstration (données fictives, mot de passe `demo1234`)

| Compte | Rôle | Usage |
|---|---|---|
| `client1` | `CLIENT` | dépôts (Angular et Telegram), suivi, notifications |
| `client2` | `CLIENT` | vérifier qu'un client ne voit pas les demandes d'un autre |
| `advisor1` | `ADVISOR` | traitement des demandes, tableau de bord |

Console Keycloak : `http://localhost:8180` (`admin`, mot de passe de `.env`). Interface Kafka, facultative :
`docker compose --profile tools up -d kafka-ui`, puis `http://localhost:8090`.

## Scénarios à tester

| # | Scénario | Comment | Résultat attendu |
|---|---|---|---|
| 1 | Dépôt Angular | `client1` : *Nouvelle demande*, confirmer | référence, statut « En attente » |
| 2 | Liaison Telegram | `client1` : page *Telegram*, puis `/lier CODE` au bot | compte associé |
| 3 | Dépôt Telegram | `/credit`, montant, durée, `oui` | référence, canal « Telegram » |
| 4 | Dépôt interrompu | `/credit`, montant, durée, puis `non` ou aucune réponse | aucune demande créée |
| 5 | Les deux demandes côté conseiller | `advisor1` : *Demandes* | les deux canaux dans la même liste |
| 6 | Décision | `advisor1` : *Traiter* la demande Telegram, avec un motif | statut mis à jour, motif conservé |
| 7 | Tableau de bord | `advisor1` : *Tableau de bord* | compteurs, délai moyen, filtre de période |
| 8 | Statut côté client | `client1` : *Mes demandes* et *Notifications* | décision et notification |
| 9 | Droits côté serveur | `python scripts/check_credit_api.py` | `35/35` : autre client, tableau de bord et décision refusés (403) |
| 10 | Consommateur arrêté | arrêter `notification-service` (Ctrl+C), décider une demande, le relancer | la notification arrive au redémarrage |
| 11 | Événement rejoué | `python scripts/replay_decision_event.py CR-XXXXXXXX` | toujours une seule notification |
| 12 | Extension : suivi | `/mes_demandes`, `/statut CR-XXXXXXXX` | ses demandes uniquement |

### Arrêter et repartir de zéro

`Ctrl+C` dans chaque terminal, puis `docker compose stop`. Pour repartir de données vides : `docker compose down`, puis
supprimer `credit-service/data` et `notification-service/data`. Les identifiants Keycloak changent alors et le compte
Telegram doit être lié à nouveau.


## Étape 1 : infrastructure Docker (Kafka et Keycloak)

Le fichier [`docker-compose.yml`](docker-compose.yml) démarre deux composants d'infrastructure :

| Conteneur | Image | Port | Rôle |
|---|---|---|---|
| `ebank-kafka` | `apache/kafka:4.4.0` (mode KRaft, un seul nœud) | 9092 | Événements de crédit |
| `ebank-kafka-init` | idem (tâche unique) | | Crée les deux topics puis s'arrête |
| `ebank-keycloak` | `quay.io/keycloak/keycloak:26.8.4` | 8180 | Authentification OpenID Connect / OAuth 2.0 |
| `ebank-kafka-ui` (optionnel) | `ghcr.io/kafbat/kafka-ui` | 8090 | Interface web pour voir les topics et les messages |

**Lancement** (Docker Desktop doit être démarré) :

```powershell
Copy-Item .env.example .env     # puis choisir les deux valeurs dans .env (fichier ignoré par git)
docker compose up -d
docker compose ps
```

Le premier démarrage télécharge les images. L'interface Kafka est optionnelle : `docker compose --profile tools up -d kafka-ui`, puis `http://localhost:8090`. `.env` contient le mot de passe de l'administrateur Keycloak et le
secret du client `ebank-bot`. Arrêt : `docker compose stop` (ou `down`, avec `-v` pour oublier les données Keycloak).

### Configuration de Kafka

| Paramètre | Valeur |
|---|---|
| Adresse pour les applications (`bootstrap-servers`) | `localhost:9092` |
| Topics | `credit.request.created` et `credit.request.decided` (1 partition) |
| Clé des messages | la référence de la demande (`CR-XXXXXXXX`) |
| Création automatique des topics | désactivée : ils sont créés par `kafka-init` |

Les services de crédit et de notification utiliseront chacun leur propre groupe de consommateurs.

### Keycloak : realm `ebank`

Le realm est **exporté dans le dépôt** ([`infra/keycloak/ebank-realm.json`](infra/keycloak/ebank-realm.json)) et importé
automatiquement au premier démarrage : l'installation est reproductible, sans configuration manuelle.
Console d'administration : `http://localhost:8180` (utilisateur `admin`, mot de passe `KEYCLOAK_ADMIN_PASSWORD` de `.env`).

| Élément | Détail |
|---|---|
| Rôles | `CLIENT` (dépose et suit ses demandes), `ADVISOR` (traite les demandes, tableau de bord), `BOT` (compte de service du bot Telegram) |
| Client `ebank-angular` | public, code d'autorisation avec PKCE (S256), redirection `http://localhost:4200/*` |
| Client `ebank-bot` | confidentiel, *client credentials* (secret `EBANK_BOT_CLIENT_SECRET`), son compte de service a le rôle `BOT` |
| Client `ebank-demo-cli` | uniquement pour les scripts de démonstration (mot de passe direct) ; les applications ne l'utilisent pas |

**Comptes de démonstration** (données fictives, mot de passe `demo1234`) :

| Utilisateur | Rôle | Usage |
|---|---|---|
| `client1` | `CLIENT` | dépôts depuis Angular et Telegram, suivi, notifications |
| `client2` | `CLIENT` | vérifier qu'un client ne voit pas les demandes d'un autre |
| `advisor1` | `ADVISOR` | traitement des demandes, tableau de bord |

Vérification faite avec les jetons réels : `client1` et `client2` obtiennent le rôle `CLIENT`, `advisor1` le rôle
`ADVISOR`, le compte de service `ebank-bot` le rôle `BOT` ; un mauvais mot de passe ou un mauvais secret est refusé.

Realm `ebank` après l'import automatique (console d'administration) :

![Keycloak : utilisateurs du realm ebank](docs/images/keycloak-users.png)

![Keycloak : rôles du realm ebank](docs/images/keycloak-roles.png)

## Étape 2 : `credit-service` (demandes de crédit et droits côté serveur)

[`credit-service`](credit-service) (port 8058) gère les demandes de crédit, avec **sa propre base** (H2 en fichier,
`credit-service/data/`, ignorée par git : les demandes survivent à un redémarrage). Il s'enregistre dans Eureka
et la gateway lui route `/credit-requests/**`.

**Règles métier** (les mêmes pour tous les canaux, Angular aujourd'hui, Telegram ensuite) :
- une demande enregistrée reçoit une **référence** (`CR-` + 8 caractères, par exemple `CR-LEBZNUXN`) et le statut
  **PENDING** (« En attente ») ;
- montant entre 1 et 10 000 000, durée entre 1 et 360 mois (sinon **400**) ;
- le conseiller l'**accepte ou la refuse avec un motif obligatoire** (sinon **400**) ;
- une demande traitée **conserve sa décision** : une seconde décision est refusée (**409**).

| Méthode | URL | Qui ? | Rôle |
|---|---|---|---|
| POST | `/credit-requests` | `CLIENT` | Dépose une demande `{amount, durationMonths}` |
| GET | `/credit-requests/mine` | `CLIENT` | Ses propres demandes |
| GET | `/credit-requests/{reference}` | `CLIENT` (la sienne) ou `ADVISOR` | Une demande |
| GET | `/credit-requests?status=` | `ADVISOR` | Toutes les demandes |
| GET | `/credit-requests/stats?from=&to=` | `ADVISOR` | Indicateurs du tableau de bord (étape 3) |
| POST | `/credit-requests/{reference}/decision` | `ADVISOR` | `{decision: ACCEPTED/REFUSED, reason}` |

**Sécurité** ([`SecurityConfig`](credit-service/src/main/java/org/aichazeroual/creditservice/security/SecurityConfig.java)) :
`credit-service` est un **serveur de ressources OAuth 2.0** (Spring Security) : chaque appel doit porter un jeton
Keycloak du realm `ebank` (`Authorization: Bearer ...`), signature et émetteur vérifiés. Les rôles viennent du
jeton (`realm_access.roles`). Les droits sont appliqués **côté serveur**, l'interface Angular ne fait que les
refléter :
- sans jeton ou avec un jeton invalide : **401** ;
- un client qui lit la demande d'un autre client, liste toutes les demandes ou décide : **403** ;
- un conseiller qui dépose une demande : **403** ;
- le propriétaire d'une demande est l'identité du jeton (`sub`, jamais un champ du corps de la requête).

**Tests** : `cd credit-service; ./mvnw test` (32 tests : API et droits avec le vrai filtre de sécurité, statistiques, événements Kafka).

Le service est enregistré dans Eureka (avec la gateway qui lui route les requêtes) :

![Eureka : credit-service enregistré](docs/images/eureka-credit-service.png)

**Scénarios avec les vrais jetons Keycloak**, à travers la gateway : démarrer Keycloak
(`docker compose up -d keycloak`), `discovery-service`, `gateway-service` et `credit-service`, puis

```powershell
python scripts/check_credit_api.py
```

Résultat obtenu : `35/35 scenarios as expected` (S1 à S14 ci-dessus, tableau de bord S15 à S19 à l'étape 3, notifications S20 à S24 à l'étape 5)

```
[OK] S1  no token                                               -> 401
[OK] S3  client1 files a request                                -> 201  CR-LEBZNUXN
[OK] S5  client2 reads client1's request                        -> 403
[OK] S6  client1 lists every request (advisor only)             -> 403
[OK] S9  client1 tries to decide                                -> 403
[OK] S11 decision without a reason                              -> 400
[OK] S12 advisor accepts with a reason                          -> 200  ACCEPTED
[OK] S13 a decided request cannot be decided again              -> 409
...
```

## Étape 3 : statistiques du tableau de bord conseiller

`GET /credit-requests/stats` (rôle `ADVISOR` uniquement : **403** pour un client, **401** sans jeton) calcule les
indicateurs du tableau de bord pour les demandes **déposées** dans une période :

```
GET /credit-requests/stats?from=2026-12-01&to=2026-12-31
{ "from": "...", "to": "...",
  "total": 4, "pending": 2, "accepted": 1, "refused": 1,
  "averageDecisionDelaySeconds": 7200,
  "byChannel": { "ANGULAR": 2, "TELEGRAM": 2 } }
```

- **Compteurs** : demandes en attente, acceptées et refusées. Les demandes des **deux canaux** (Angular et Telegram)
  alimentent les mêmes chiffres ; `byChannel` montre leur origine.
- **Délai moyen** : moyenne, en secondes, du temps entre le dépôt et la décision, calculée sur les demandes
  **déjà traitées** uniquement (une demande en attente n'a pas de délai) ; `null` si aucune n'est traitée.
- **Filtre de période** : `from` et `to` (format `yyyy-MM-dd`) portent sur la date de dépôt, tous deux **inclus**
  (le dernier jour va jusqu'à 23:59:59), tous deux facultatifs ; fuseau horaire du serveur. Une période
  inversée ou une date invalide donne **400**.

**Tests** (`CreditStatsApiTests`, avec des horaires choisis) : base vide, compteurs et délai moyen exact
(1 h et 3 h donnent 7200 s, les demandes en attente ne comptent pas), canaux mélangés, filtre de période, dernier
jour inclus, période invalide, droits.

**Avec les vrais jetons** : le script `python scripts/check_credit_api.py` vérifie aussi le tableau de bord
(`27/27 scenarios as expected`) : un client est refusé, les totaux sont cohérents avec la liste complète, une
période passée donne 0, un nouveau dépôt ajoute une demande en attente, puis la décision du conseiller la
fait passer de « en attente » à « refusée ».

## Étape 4 : événements Kafka du `credit-service`

Le `credit-service` publie un événement sur Kafka **à la création** d'une demande (quel que soit le canal) puis **à
la décision** du conseiller.

| Topic | Événement | Clé du message |
|---|---|---|
| `credit.request.created` | `CREDIT_REQUEST_CREATED` | référence de la demande |
| `credit.request.decided` | `CREDIT_REQUEST_DECIDED` | référence de la demande |

Chaque événement porte un **`eventId` unique** (UUID). Exemple, lu avec `kafka-console-consumer` sur le vrai Kafka :

```
CR-N88HQVNT  {"eventId":"e305aaf4-...","eventType":"CREDIT_REQUEST_CREATED","occurredAt":"2026-12-21T17:07:38.774754Z",
              "reference":"CR-N88HQVNT","requesterId":"aabcebc0-...","requesterUsername":"client1","amount":25000,
              "durationMonths":24,"channel":"ANGULAR","status":"PENDING"}
CR-N88HQVNT  {"eventId":"a8f87579-...","eventType":"CREDIT_REQUEST_DECIDED", ..., "decision":"ACCEPTED","reason":"...","decidedBy":"advisor1"}
```

### Publier « après l'enregistrement en base » : le pattern *outbox*

Envoyer le message directement depuis le code d'enregistrement poserait deux problèmes : un message envoyé pour une
transaction ensuite annulée, ou une demande enregistrée dont l'événement est perdu parce que Kafka est arrêté. Le
service utilise donc une **table d'envoi** (`outbox_event`) :

1. dans **la même transaction** que la demande ou la décision, l'événement est écrit dans `outbox_event`
   ([`OutboxRecorder`](credit-service/src/main/java/org/aichazeroual/creditservice/outbox/OutboxRecorder.java)) ;
   la demande et son événement existent donc ensemble, ou pas du tout ;
2. **après le commit**, un
   [`OutboxPublisher`](credit-service/src/main/java/org/aichazeroual/creditservice/outbox/OutboxPublisher.java)
   (toutes les 500 ms) envoie les événements en attente à Kafka, **dans l'ordre**, avec la référence comme clé,
   puis les marque comme envoyés.

Si Kafka est arrêté, **le client n'est pas affecté** : la demande est enregistrée normalement et l'événement attend
dans la table (un seul avertissement dans les logs) ; il est envoyé dès que Kafka revient, sans perte et sans
dépasser les événements suivants. La livraison est « au moins une fois » : un arrêt du service entre l'envoi et le
marquage renverrait l'événement, c'est pourquoi les consommateurs ignorent les doublons grâce à l'`eventId`
(`notification-service`, étape 5). Un seul partition par topic conserve l'ordre global.

### Les événements dans Kafka

Vus avec l'interface optionnelle Kafka UI : les deux topics, puis les messages de `credit.request.created`, dont la
**clé est la référence** de la demande.

![Kafka UI : les topics credit.request.created et credit.request.decided](docs/images/kafka-topics.png)

![Kafka UI : messages du topic credit.request.created, clé = référence](docs/images/kafka-created-messages.png)

### Vérification

- **Tests** (`CreditEventsTests`, Kafka simulé) : contenu et clé de l'événement, rien n'est envoyé par la requête
  elle-même, l'événement `decided` part après `created`, `eventId` uniques, un appel refusé (409, 400, 403) ne publie
  rien, **panne de Kafka puis reprise sans perte**, ordre conservé après une panne.
- **Vrai Kafka** (`docker compose`, topics lus avec `kafka-console-consumer`) : les messages ont la référence pour
  clé. Panne simulée avec `docker stop ebank-kafka` : un dépôt répond **201 en 0,02 s** et une décision **200 en
  0,05 s**, le log indique `Kafka is not available, 2 event(s) wait in the outbox` ; après `docker start`, le log
  indique `Kafka is available again: 2 waiting event(s) sent` et les deux événements sont dans les topics.

Configuration (`credit-service/src/main/resources/application.properties`) : `spring.kafka.bootstrap-servers=localhost:9092`,
`acks=all`, délais courts pour détecter vite une panne (3 s).

## Étape 5 : `notification-service` (notifications sans doublon)

[`notification-service`](notification-service) (port 8059, base H2 en fichier propre) **consomme les événements de
décision** (`credit.request.decided`) et enregistre une **notification** que le client consulte. Il s'enregistre
dans Eureka et la gateway lui route `/notifications/**`.

**Consommateur Kafka** ([`CreditDecisionListener`](notification-service/src/main/java/org/aichazeroual/notificationservice/kafka/CreditDecisionListener.java)) :
groupe `notification-service`, `auto-offset-reset=earliest`, offsets validés **après** le traitement de chaque
message. Conséquence : une décision publiée pendant que le service est arrêté est lue à son redémarrage.
Un message illisible ou incomplet est signalé dans les logs puis ignoré, il ne bloque pas le topic.

**Pas de doublon** : chaque événement porte un `eventId` unique. La notification est enregistrée **une seule fois par
`eventId`**, par deux protections : une vérification avant l'enregistrement, et une **contrainte d'unicité en base**
qui arrête deux consommateurs traitant le même événement en même temps. Un événement rejoué ne crée rien.

| Méthode | URL | Qui ? | Rôle |
|---|---|---|---|
| GET | `/notifications/mine` | `CLIENT` | Ses notifications (décision, motif, montant...), les plus récentes d'abord |
| GET | `/notifications/mine/unread-count` | `CLIENT` | Nombre de notifications non lues |
| POST | `/notifications/{id}/read` | `CLIENT` (la sienne) | Marque comme lue (**403** pour celle d'un autre client) |

Même sécurité que `credit-service` (jeton Keycloak, **401** sans jeton) : le destinataire est l'identité du jeton ;
un conseiller ou le bot reçoivent **403**.

**Tests** (`cd notification-service; ./mvnw test`, 15 tests) : trois réceptions du même événement = une notification,
huit consommateurs simultanés = une notification, messages illisibles ou incomplets ignorés, API et droits, et un test
avec un **vrai broker Kafka embarqué** (un message illisible, le même événement envoyé deux fois, un autre événement :
exactement deux notifications).

### Scénario de la démonstration, vérifié sur le vrai Kafka

1. **Arrêt du consommateur** : on arrête `notification-service`.
2. **Décision pendant l'arrêt** : `client1` dépose une demande, le conseiller l'accepte. Dans Kafka le groupe
   `notification-service` a un **retard de 1** (offset 7 sur 8) : l'événement attend dans le topic.
3. **Redémarrage** : `notification-service` redémarre, lit l'événement en attente et le client reçoit sa
   notification (retard 0).
4. **Rejeu du même événement** :
   ```powershell
   python scripts/replay_decision_event.py CR-E4Q65N9C
   ```
   Le script republie, à l'identique (même clé, même `eventId`), l'événement lu dans le topic. Le log du service indique
   `Event da887d6d-... already processed: no new notification` et le client n'a toujours **qu'une** notification.

Le topic contient deux fois le même événement (offsets 7 et 8, même clé et même `eventId`) et le groupe de consommation
n'a plus de retard :

![Kafka UI : l'événement CR-E4Q65N9C présent deux fois (original et rejeu)](docs/images/kafka-decided-replay.png)

![Kafka UI : groupe notification-service, retard 0](docs/images/kafka-consumer-group.png)

Les scénarios S20 à S24 de `python scripts/check_credit_api.py` vérifient aussi, avec de vrais jetons, que le client est
notifié de la décision (par Kafka), que les autres clients ne voient pas sa notification, que le conseiller n'a pas
de notifications et que le compteur de non lues baisse après lecture.

## Étape 6 : Angular, connexion Keycloak et droits par rôle

L'application Angular exige maintenant une **connexion** : sans session, le navigateur est envoyé sur la page de
connexion de Keycloak (en français), puis revient dans l'application. Toute l'interface est en **français**.

![Page de connexion Keycloak](docs/images/keycloak-login.png)

**Comment ça marche** :
- **OpenID Connect, flux « code d'autorisation » avec PKCE** (client public `ebank-angular`, `keycloak-js`) :
  l'application ne voit jamais le mot de passe, elle reçoit un jeton d'accès.
  [`AuthService`](ebank-frontend/src/app/auth/auth.service.ts) l'initialise avant le démarrage de l'application
  (`provideAppInitializer`), lit les rôles du jeton et le renouvelle quand il va expirer.
- **Jeton sur les appels** : [`authInterceptor`](ebank-frontend/src/app/auth/auth.interceptor.ts) ajoute
  `Authorization: Bearer ...` aux appels vers la gateway et vers l'assistant, **et seulement à eux** (jamais vers un autre
  site). Une réponse **401** renvoie vers la page de connexion. Vérifié dans Chrome : la requête `OPTIONS` de pré-vérification CORS
  n'a pas d'en-tête (c'est normal), la requête `GET /accounts` porte le jeton.
- **Gardes par rôle** ([`roleGuard`](ebank-frontend/src/app/auth/role.guard.ts)) : les pages `Comptes` et `Assistant`
  donnent accès aux données de tous les clients, elles sont réservées au **conseiller** ; un client qui ouvre
  l'adresse reçoit la page « Accès refusé ». La navbar n'affiche que les pages permises et le nom de l'utilisateur
  avec un bouton **Se déconnecter** (déconnexion Keycloak, retour à la page de connexion).

> Les gardes améliorent l'interface mais ne sont **pas** la sécurité : les droits sont appliqués par les serveurs
> (403), pour les demandes de crédit, les notifications et la liaison Telegram.
>
> **Limite connue :** `customer-service`, `ebank-service` et `ai-agent` (parties 1 et 2) ne sont **pas** protégés par
> Keycloak. Les pages `Comptes` et `Assistant` sont réservées au conseiller dans l'interface seulement : ces services
> répondent aussi sans jeton. De même, toute personne qui écrit au bot Telegram ou Discord peut interroger l'assistant
> sur les clients et les comptes, et lui en faire créer.

| Compte | Ce qu'il voit |
|---|---|
| `client1` (rôle `CLIENT`) | Accueil seulement ; `/comptes` → « Accès refusé » |
| `advisor1` (rôle `ADVISOR`) | Accueil, Comptes, Assistant |

![Un client ouvre /comptes : accès refusé](docs/images/angular-acces-refuse.png)

![Le conseiller : accueil avec Comptes et Assistant](docs/images/angular-accueil-conseiller.png)

![Le conseiller : page Comptes (appel avec le jeton)](docs/images/angular-comptes-conseiller.png)

**Tests** : `cd ebank-frontend; npm test` (31 tests : garde de rôle, intercepteur de jeton, navbar selon le rôle,
accueil, accès refusé, et les pages existantes traduites en français). Vérification réelle dans Chrome avec le vrai
Keycloak : redirection vers la connexion, connexion de `client1` puis `advisor1`, pages permises ou refusées,
déconnexion.

> Les pages `Accounts` et `Chatbot` de la partie 3 s'appellent désormais `Comptes` (`/comptes`) et `Assistant`
> (`/assistant`) ; les captures de la partie 3 ci-dessus montrent l'ancienne interface en anglais.
> Le realm Keycloak définit le français comme langue par défaut. Si les données Keycloak sont remises à zéro
> (`docker compose down`), les identifiants des utilisateurs changent : supprimer aussi `credit-service/data` et
> `notification-service/data`.

## Étape 7 : l'espace client dans Angular

Un client (`client1`, rôle `CLIENT`) dispose de trois pages, réservées à son rôle (garde `roleGuard('CLIENT')`) ;
les droits réels restent appliqués par `credit-service` et `notification-service`.

| Page | Adresse | Rôle |
|---|---|---|
| Nouvelle demande | `/nouvelle-demande` | Formulaire montant et durée, récapitulatif, confirmation, référence |
| Mes demandes | `/mes-demandes` | Ses demandes (web **et** Telegram) avec statut, motif et date de décision |
| Notifications | `/notifications` | Décisions du conseiller, lues dans `notification-service` ; pastille de non lues dans la navbar |

### Déposer une demande

1. **Formulaire** : montant (1 à 10 000 000 MAD) et durée (entier, 1 à 360 mois). Les erreurs s'affichent en français
   sous le champ concerné et rien n'est envoyé tant que le formulaire est invalide.
2. **Récapitulatif** : le client vérifie sa demande et peut **Modifier**. **Aucun envoi n'a lieu avant la
   confirmation** (vérifié : le serveur ne contient toujours aucune demande à ce stade).
3. **Confirmation** : `POST /credit-requests` par la gateway ; le client reçoit la **référence** de sa demande.
   Le bouton est désactivé pendant l'envoi : **trois clics rapides ne créent qu'une seule demande** (vérifié dans Chrome
   en comptant les demandes du client avant et après). En cas d'erreur (service arrêté, serveur injoignable) un
   message s'affiche et le client peut réessayer.

L'identité du client n'est **jamais** envoyée dans le formulaire : `credit-service` la lit dans le jeton Keycloak.

![Récapitulatif avant la confirmation](docs/images/client-recapitulatif.png)

![Demande enregistrée, avec sa référence](docs/images/client-depot-confirme.png)

### Suivre sa demande et être notifié

Quand le conseiller décide, `credit-service` publie l'événement sur Kafka, `notification-service` l'enregistre et la
page **Notifications** l'affiche (« Votre demande ... a été acceptée », avec le motif). La navbar interroge le
compteur de non lues toutes les 15 secondes ; si `notification-service` est arrêté, la pastille garde sa dernière
valeur et le reste de l'application continue de fonctionner. Marquer une notification comme lue fait baisser le compteur.

![Notification reçue, pastille 1 dans la navbar](docs/images/client-notifications.png)

La page **Mes demandes** affiche ensuite le statut mis à jour et le motif :

![Mes demandes : demande acceptée avec son motif](docs/images/client-mes-demandes.png)

Les montants et dates sont au format français (`15 000,00 MAD`, `21/12/2026 18:34`).

### Vérification

- **Tests** : `cd ebank-frontend; npm test` (59 tests). Pour le dépôt : champs obligatoires et bornes, récapitulatif sans
  appel au serveur, retour au formulaire, envoi unique avec plusieurs clics, erreur 503 puis nouvel essai, serveur
  injoignable. Pour les listes : statuts et couleurs, vide, erreur, actualisation. Pour les notifications : texte,
  marquage comme lue, compteur, service arrêté. Les gardes de chaque route (client ou conseiller) sont testées.
- **Navigateur réel** (Chrome, Keycloak, Kafka, gateway et tous les services) : connexion de `client1`, formulaire vide
  refusé, récapitulatif, confirmation (trois clics = une demande), liste « En attente », décision du conseiller,
  notification reçue par Kafka avec la pastille « 1 », lecture de la notification, liste « Acceptée » avec le motif.
- `python scripts/check_credit_api.py` : `35/35 scenarios as expected`.

## Étape 8 : l'espace conseiller dans Angular

Le conseiller (`advisor1`, rôle `ADVISOR`) dispose de deux pages réservées à son rôle (garde `roleGuard('ADVISOR')`) :

| Page | Adresse | Rôle |
|---|---|---|
| Demandes | `/demandes` | Toutes les demandes, filtre par statut, décision avec motif |
| Tableau de bord | `/tableau-de-bord` | Compteurs, délai moyen, filtre sur la période de dépôt |

### Consulter et traiter les demandes

La liste affiche **les demandes des deux canaux** (colonne « Canal » : Application web ou Telegram) avec le client,
le montant, la durée, le statut et, une fois traitée, la décision, son motif et le conseiller. Le bouton **Traiter**
n'apparaît que sur les demandes en attente.

![Demandes de deux clients, toutes en attente](docs/images/conseiller-demandes.png)

Un panneau permet d'**Accepter** ou de **Refuser** avec un **motif obligatoire** (un motif vide ou fait d'espaces est
refusé dans la page : rien n'est envoyé). Le bouton est désactivé pendant l'envoi, donc plusieurs clics n'envoient
qu'une décision. Si le serveur répond **409** (demande déjà traitée par un autre conseiller), la page l'explique et
recharge l'état réel de la liste. La décision est ensuite publiée sur Kafka et le client en est notifié (étape 7).

![Décision : le motif est obligatoire](docs/images/conseiller-motif-obligatoire.png)

![Après la décision : demande acceptée, avec son motif](docs/images/conseiller-apres-decision.png)

### Tableau de bord

Il affiche, pour les demandes **déposées** dans la période choisie, le nombre de demandes **en attente, acceptées et
refusées**, le total, le **délai moyen entre le dépôt et la décision** (sur les demandes déjà traitées, écrit
« 1 min 16 s », « 2 h 15 min »...) et la répartition par canal. Le **filtre de période** (dates de début et de fin,
incluses, chacune facultative) est refusé dans la page si la fin précède le début ; **Réinitialiser** supprime le
filtre. Les chiffres viennent de `GET /credit-requests/stats` (étape 3) : les demandes d'Angular et de Telegram
alimentent les mêmes indicateurs.

![Tableau de bord du conseiller, période du jour](docs/images/conseiller-tableau-de-bord.png)

### Vérification

- **Tests** : `cd ebank-frontend; npm test` (93 tests). Pour les demandes : deux canaux dans la liste, « Traiter »
  seulement sur les demandes en attente, filtre envoyé au serveur, motif obligatoire (vide ou espaces), décision
  envoyée une seule fois malgré plusieurs clics, refus, 409, annulation. Pour le tableau de bord : compteurs, délai
  absent, période envoyée, début seul ou fin seule, période inversée sans appel au serveur, réinitialisation.
- **Navigateur réel** (Chrome, Keycloak, Kafka, gateway, services) : `client1` et `client2` déposent trois demandes ;
  `advisor1` les voit, essaie de décider sans motif (refusé), accepte la première avec un motif dans l'interface,
  refuse la deuxième, filtre « En attente » (une seule ligne). Tableau de bord : 1 en attente, 1 acceptée, 1 refusée,
  3 au total, délai moyen **1 min 16 s**, identique aux 76 s de l'API ; une période dans le futur donne 0, la période du
  jour donne 3, une période inversée est refusée.
- Un défaut a été trouvé grâce à la capture : l'intitulé de la période affichait « du 20/12 » pour le 21/12, car il
  reprenait les instants renvoyés par le serveur dans le fuseau du navigateur. Il est maintenant écrit à partir des
  dates saisies, et un test le vérifie.

## Étape 9 : liaison du compte Telegram à l'identité du client

Pour déposer une demande depuis Telegram, le bot doit savoir **quel client E-Bank** lui écrit, sans croire ce que dit
la personne dans le chat. La liaison se fait donc depuis une session **Angular authentifiée** (identité vérifiée
par Keycloak) :

1. Le client ouvre la page **Telegram** (`/telegram`), connecté, et génère un **code à 6 chiffres**.
2. Il envoie `/lier CODE` à son bot Telegram.
3. Le bot appelle l'outil MCP `linkTelegramAccount` de `credit-service` avec **l'identifiant Telegram de l'expéditeur
   fourni par Telegram** (jamais pris dans le texte) et le code. `credit-service` associe ce compte Telegram à
   l'identité du client qui a généré le code.
4. La page Angular, qui surveille l'état, affiche la liaison dès qu'elle est faite.

![Page Telegram : code de liaison et compte à rebours](docs/images/telegram-code-angular.png)

### Règles

| Règle | Détail |
|---|---|
| Code | 6 chiffres aléatoires, **valable 10 minutes**, **à usage unique** |
| Un nouveau code | annule le précédent du même client |
| Le dernier lien gagne | un compte Telegram passe à la nouvelle identité ; un client qui lie un nouveau compte libère l'ancien |
| Essais limités | après **5 codes faux en 10 minutes**, le compte Telegram est bloqué quelques minutes, même avec le bon code (un code à 6 chiffres ne doit pas pouvoir être deviné) |
| Dissocier | bouton **Dissocier** (avec confirmation) dans Angular |

API de `credit-service` pour Angular (rôle `CLIENT`, l'identité est celle du jeton) : `POST /telegram-link/code`,
`GET /telegram-link` (état), `DELETE /telegram-link`. Un conseiller ou le bot reçoivent **403**.

### Sécurité du bot et de MCP

- Le serveur MCP de `credit-service` (`/mcp`) est **réservé au rôle `BOT`** : sans jeton **401**, client ou conseiller
  **403** (vérifié par des tests et sur le service qui tourne).
- Le bot s'authentifie avec le **compte de service Keycloak `ebank-bot`** (flux *client credentials*,
  [`BotTokenProvider`](ai-agent/src/main/java/org/aichazeroual/aiagent/credit/BotTokenProvider.java)). Le secret vient
  du fichier `.env` (ignoré par git) : `ai-agent` le lit sans qu'il apparaisse dans le code ni dans les logs.
- Les outils du bot sont appelés par le **code** du bot, avec un client MCP séparé
  ([`CreditMcpClient`](ai-agent/src/main/java/org/aichazeroual/aiagent/credit/CreditMcpClient.java)) : ils ne sont
  **jamais donnés au modèle de langage**, qui ne peut donc pas lier un compte ni, plus tard, déposer une demande.
  Les commandes (`/start`, `/lier`, `/aide`) sont traitées par
  [`TelegramCommands`](ai-agent/src/main/java/org/aichazeroual/aiagent/telegram/TelegramCommands.java), sans IA.
- Si `credit-service` est arrêté, le bot répond « Le service de crédit est momentanément indisponible » ; la connexion MCP
  est rouverte automatiquement une fois en cas d'échec.

### Vérification réelle avec Telegram

Tests : `credit-service` (54 tests : codes, expiration à 10 min, usage unique, dernier lien gagnant, blocage après
5 échecs, droits, sécurité de `/mcp`), `ai-agent` (21 tests : commandes, client MCP, jeton) et Angular (105 tests,
dont la page Telegram : code, compte à rebours, expiration, détection de la liaison, dissociation).

Essai avec le vrai bot : `/lier 000000` est refusé (❌), le bon code est accepté (✅), le même code envoyé une deuxième fois est
refusé (usage unique). Les logs montrent une seule liaison et l'API indique `client1` lié, `client2` non lié ; la page
Angular a affiché la liaison toute seule.

![Conversation Telegram : mauvais code, bon code, code réutilisé](docs/images/telegram-liaison-bot.png)

![Page Telegram après la liaison](docs/images/telegram-liaison-angular.png)

## Étape 10 : déposer une demande depuis Telegram (via MCP)

Une fois son compte lié (étape 9), le client envoie **`/credit`** à son bot. Le bot recueille le montant et la durée,
**récapitule**, puis attend un **« oui » explicite** avant d'appeler l'outil MCP `submitCreditRequest` de
`credit-service`, et renvoie la **référence** de la demande.

### La confirmation est dans le code, pas dans l'IA

La conversation est un **automate d'états** écrit en code
([`CreditConversation`](ai-agent/src/main/java/org/aichazeroual/aiagent/telegram/CreditConversation.java)) : montant,
durée, récapitulatif, confirmation. L'IA n'intervient pas et ne voit jamais ces outils. Rien n'est envoyé à
`credit-service` avant le « oui » :

| Situation | Résultat |
|---|---|
| « non », « annuler » ou `/annuler`, à n'importe quelle étape | « Demande annulée. Aucune demande n'a été enregistrée. » |
| Réponse autre qu'un « oui » explicite (« peut-être », « ok », « 👍 »...) | le bot redemande, **rien n'est enregistré** |
| Le client s'arrête (conversation interrompue) | **aucune demande créée** |
| Récapitulatif non confirmé en **10 minutes** | il expire : un « oui » oublié bien plus tard ne peut pas le valider |
| Deux « oui » au même moment | **une seule demande** (le second reçoit « en cours d'enregistrement ») |
| `credit-service` arrêté au moment du « oui » | « la demande n'a PAS été enregistrée », le client peut répondre « oui » pour réessayer |
| Compte Telegram non lié | le bot refuse dès `/credit` et explique comment le lier |

Le bot comprend plusieurs écritures : `15000`, `15 000`, `15000,50`, `15.000,50`, `15 000 MAD` ; `36`, `36 mois`, `3 ans`. Les
limites sont les mêmes que dans le formulaire web (1 à 10 000 000 MAD, 1 à 360 mois).

### L'outil MCP `submitCreditRequest` (`credit-service`)

- **Identité** : le client est retrouvé grâce à la **liaison** faite dans Angular, à partir de l'identifiant Telegram fourni
  par Telegram ; il n'est jamais lu dans le texte ou dans les arguments.
- **Mêmes règles que le web** : même validation, même service, même référence, statut **En attente**, canal **`TELEGRAM`**,
  même événement Kafka `credit.request.created` (avec le canal `TELEGRAM`). La demande apparaît dans l'espace Angular du client.
- **Idempotent** : le bot envoie un identifiant de confirmation propre à chaque récapitulatif. Deux appels avec le même
  identifiant (réessai après une réponse perdue, ou appels simultanés) **ne créent qu'une demande** : la contrainte d'unicité
  en base règle le cas de deux appels au même instant.
- Accessible **uniquement au rôle `BOT`** (compte de service Keycloak du bot), comme tout le serveur MCP.

### Essai réel avec Telegram

Essai 1 : `/credit`, 15000, 36, le récapitulatif s'affiche, « peut-êtr » (une faute de frappe) est refusé, « non » annule.
Aucune demande n'est créée.

![Telegram : récapitulatif, réponse refusée, annulation](docs/images/telegram-credit-annule.png)

Essai 2 : `/credit`, 8000, 12, « oui » : la demande est enregistrée et la référence est renvoyée.

![Telegram : confirmation et référence de la demande](docs/images/telegram-credit-depose.png)

Contrôle sur les services : `client1` n'avait qu'**une seule** demande (`CR-6YNBCW5P`, 8 000 MAD, 12 mois, **canal Telegram**) ;
l'essai annulé n'a rien créé ; l'événement Kafka `credit.request.created` de cette demande porte `"channel":"TELEGRAM"`.

### Démonstration : deux dépôts du même compte, un par canal

Le même compte `client1` dépose une demande depuis **Angular** (`CR-XST7Z2QZ`, 20 000 MAD sur 48 mois, en plus de celle de
Telegram), puis `advisor1` ouvre son espace, retrouve **les deux demandes** et traite celle de Telegram. Vérifié dans un
vrai navigateur (Chrome, Keycloak, Kafka, services) :

1. `client1` dépose la demande depuis Angular.
2. `advisor1` voit les deux demandes, avec leur canal (Application web et Telegram).
3. `advisor1` accepte celle de **Telegram** avec un motif.
4. Le **tableau de bord** est mis à jour : 1 en attente, 1 acceptée, 2 au total, délai moyen 1 min 55 s, canal de dépôt
   « Application web : 1, Telegram : 1 ».
5. `client1` reçoit la notification (pastille « 1 ») et voit dans « Mes demandes » le statut **Acceptée** de la demande
   Telegram avec le motif, l'autre restant **En attente**.

![Le client dépose une demande depuis Angular](docs/images/demo-client-depot-angular.png)

![Le conseiller retrouve les deux demandes, de deux canaux](docs/images/demo-conseiller-deux-canaux.png)

![Tableau de bord : un dépôt par canal, une demande acceptée](docs/images/demo-tableau-de-bord-canaux.png)

![Espace client : la demande Telegram est acceptée, l'autre en attente](docs/images/demo-client-deux-demandes.png)

### Vérification automatique

- `credit-service` : 67 tests (13 pour l'outil : identité tirée de la liaison, canal Telegram, événement Kafka, refus sans liaison,
  mêmes limites que le web, **idempotence y compris avec 8 appels simultanés**, identifiant d'un autre client refusé).
- `ai-agent` : 53 tests (24 pour la conversation : confirmation explicite, interruption, annulation, expiration à 10 minutes,
  « oui » ambigus refusés, double « oui », erreur de service avec réessai sous le même identifiant, formats du montant et de la durée).
- Angular : 109 tests.
- Un défaut a été corrigé au passage : le rafraîchissement de la pastille de notifications (toutes les 15 secondes) faisait tourner
  le spinner de la page ; c'est maintenant une requête « de fond » qui n'affiche pas de chargement (tests ajoutés).

## Extension choisie : suivi des demandes via Telegram

Le client consulte depuis le bot **l'état de ses propres demandes**, quel que soit le canal du dépôt (application web ou
Telegram), avec la décision et son motif.

| Commande | Réponse du bot |
|---|---|
| `/mes_demandes` | ses demandes, les plus récentes d'abord (10 au maximum, avec le total) : statut, référence, montant, durée, date, canal et décision |
| `/statut CR-XXXXXXXX` | le détail d'une de ses demandes |

### Outils MCP (`credit-service`)

`getMyCreditRequests` et `getMyCreditRequest`, réservés au rôle `BOT` comme tout le serveur MCP :

- le client est retrouvé grâce à la **liaison** faite dans Angular, à partir de l'identifiant fourni par Telegram, jamais à
  partir d'un nom ou d'un identifiant écrit dans le chat ;
- **seules les demandes de ce client** sont renvoyées ;
- la référence d'**un autre client** reçoit exactement la même réponse qu'une référence qui n'existe pas : le bot ne permet
  pas de deviner quelles demandes existent ;
- les outils ne modifient rien. Ils ne sont pas donnés au modèle de langage : les commandes sont traitées par le code
  ([`RequestTracking`](ai-agent/src/main/java/org/aichazeroual/aiagent/telegram/RequestTracking.java)).

### Essai réel avec Telegram

`/mes_demandes` puis le détail d'une demande acceptée :

![Telegram : liste de mes demandes et détail d'une demande](docs/images/suivi-telegram-mes-demandes.png)

Détail d'une demande en attente, puis la référence d'un autre client (`CR-AAFPSLY3`, demande de `client2`) et une
référence inexistante : **même réponse**.

![Telegram : statut en attente, demande d'un autre client et référence inconnue](docs/images/suivi-telegram-statut.png)

**Tests** : 13 tests des outils dans `credit-service` (isolation entre clients, compte non lié ou dissocié, décision et
motif, limite de 10, références mal formées, aucune modification) et les tests des commandes dans `ai-agent`.

> Les secrets de la partie 2 (clés API, tokens de bots) vont dans `secrets.properties` ou `.env`,
> déjà ignorés par git.
