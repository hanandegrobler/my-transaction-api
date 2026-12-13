# my-transaction-api

This is an API service to provide a user access to transaction data: not just a list of transactions, but what they
mean.

The full technical details are in **[TECH-SPEC.md](TECH-SPEC.md)**.

---

## Problem statement

A bank's transactions come from many systems: card machines (POS), EFTs and debit orders. Each arrives on its own
stream, in large volumes, and sometimes twice or malformed.

What a customer sees at the end is usually a raw list: `CHECKERS SANDTON 2231`, `DEBIT ORDER 00418`,
`SNAPSCAN*T MOKOENA`. That list answers *"what happened?"* but not the questions people actually have:

- **Where does my money go?** Spending is scattered across hundreds of lines with cryptic descriptions.
- **Am I spending more than last month?** Nobody adds it up by hand.
- **What am I still paying for?** Subscriptions and debit orders are easy to forget, and they keep running.
- **Is this payment normal?** An unusually large payment hides among ordinary ones until the statement arrives.

And the bank has to answer those questions **at volume, without losing or double-counting a transaction, and without
any customer ever seeing another customer's data.**

---

## My approach

**1. Ingest reliably, at volume.**
Each source publishes to its own Kafka topic. The service reads messages in batches of up to 500 and saves each batch
with **one SQL statement**, about **10,000 transactions a second** on a laptop (against about 180 one at a time).
Every transaction has a unique reference, so a message delivered twice is saved once. A bad message goes to a
**dead-letter topic** on its own; the good messages around it are still saved.

**2. Give every transaction a meaning.**
As it's saved, each transaction is **categorised** (Groceries, Fuel, Eating out ...) by rules stored in the database:
first by its description (`CHECKERS` → Groceries), then by the card network's merchant category code. Each
transaction records *which rule* chose its category, so the answer to "why is this Groceries?" is always available.

**3. Turn transactions into answers.**
The REST API answers the customer's questions directly:

| The question | The endpoint |
|---|---|
| Where does my money go? | `spending-by-category`, `top-merchants` |
| Am I spending more than before? | `spending-comparison` (this month so far against the same days last month), `monthly` |
| What am I still paying for? | `recurring`: payments to the same merchant, about the same amount, about once a month |
| Is this payment normal? | `unusual`: payments more than 3 times the customer's usual amount in that category |
| What happened? | `transactions`, searchable and filterable, and `summary` |

The heavy lifting happens **in the database** (sums, medians, month boundaries in South African time), so the API
reads a few rows instead of thousands. Amounts in different currencies are never added together.

**4. Secure by default.**
Keycloak logs people in (OAuth 2.0 with PKCE); the API checks every token. A customer can only read **their own**
client, checked twice: at the URL and on every endpoint, and a test fails the build if an endpoint has no rule.
**Every connection is encrypted**, including mutual TLS between the service and Kafka.

**5. Built to run, not just to demo.**
Metrics, logs and traces go to a **Grafana dashboard** through OpenTelemetry. **116 tests** run against real
Postgres, Kafka and Keycloak in containers. GitHub Actions builds, tests and scans every change for security bugs,
leaked secrets and vulnerable dependencies.

```
POS system          ──► pos-transactions          ─┐
EFT system          ──► eft-transactions          ─┼──► my-transaction-api ──► Postgres ──► REST API
Debit order system  ──► debit-order-transactions  ─┘           │
                                                               ├──► <topic>-dlt (rejected messages)
                                                               └──► Grafana (metrics, traces, logs)
```

---

## Customer segmentation

Different people use the same data for different reasons. Each segment is a role in Keycloak, and each sees only what
it needs.

| Segment | Who they are | What they need | What they get |
|---|---|---|---|
| **Retail customers** (`customer`) | Account holders, through the bank's app or website | To understand and control their own money | Their own transactions and every insight, for **their client only**. Another client's data simply doesn't exist for them |
| **Support staff and bank systems** (`support`) | Call-centre agents helping a customer; other bank services (logging in as a system, not a person) | To see what the customer sees, for any customer | Any client's transactions and insights, plus the service's health and metrics |
| **Category rules team** (`rules-admin`) | The people who maintain the categorisation rules | To know where the rules fall short | The most common **uncategorised merchants** across all clients, to decide which rules to add next |

Within retail customers, the insights serve different needs:

| Customer | Most useful insight |
|---|---|
| **Budgeting:** wants to know where the money goes | Spending by category, top merchants, the monthly trend |
| **Subscription-heavy:** streaming, gym, insurance | Recurring payments, with what they cost per month and when the next one is due; ones that have stopped are marked inactive |
| **Security-conscious:** watching for fraud or mistakes | Unusual payments, flagged against their own normal spending |
| **Multi-currency:** travels or shops abroad | Every figure split per currency, never mixed |

`docs/customer-view.html` shows what a retail customer's screen could look like, built only from these endpoints.

---

## Try it

You need **Java 25** and **Docker**. Create the local certificates once (Git Bash on Windows), then start the app:

```bash
./scripts/generate-certs.sh
./mvnw spring-boot:run        # Windows: mvnw.cmd spring-boot:run
```

Spring Boot starts Postgres, Kafka, Kafka UI, Keycloak and Grafana from `compose.yaml`.

| Tool | Link |
|---|---|
| Swagger UI | https://localhost:8443/swagger-ui.html (click **Authorize**, log in as `customer1` / `customer1`) |
| Kafka UI | http://localhost:8091 (post transactions to a topic) |
| Grafana | http://localhost:3000/d/my-transaction-api |
| Keycloak | https://localhost:8543 (admin / admin) |

Run the tests (Docker needed): `./mvnw verify`.

## Tech stack

Java 25, Spring Boot 4.2, Postgres 19 (Flyway), Kafka 4.4, Keycloak 26, OpenTelemetry with Grafana, Testcontainers,
GitHub Actions.

## More detail

| Topic | In TECH-SPEC.md |
|---|---|
| Message format and what happens to bad messages | [Sending transactions](TECH-SPEC.md#sending-transactions) |
| Every endpoint, with parameters and examples | [API](TECH-SPEC.md#api) |
| Roles, test users and tokens | [Security](TECH-SPEC.md#security) |
| Certificates and TLS | [Transport security](TECH-SPEC.md#transport-security-tls) |
| Category rules | [Categories](TECH-SPEC.md#categories) |
| Batching, partitions and the load test | [Throughput](TECH-SPEC.md#throughput) |
| Migrations and indexes | [Database](TECH-SPEC.md#database) |
| Dashboard, metrics and logs | [Observability](TECH-SPEC.md#observability) |
| What each test covers | [Tests](TECH-SPEC.md#tests) |
| Where the code is | [Project layout](TECH-SPEC.md#project-layout) |
