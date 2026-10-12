# Project-Ebanking-Architecture-Microservices

Application e-banking en architecture micro-services (Spring Boot 4.1, Spring Cloud, Java 25).

## Services

| Service | Port | Rôle |
|---|---|---|
| `customer-service` | 8056 | Gestion des clients |
| `ebank-service` | 8057 | Gestion des comptes bancaires |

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

> Les secrets de la partie 2 (clés API, tokens de bots) vont dans `secrets.properties` ou `.env`,
> déjà ignorés par git.
