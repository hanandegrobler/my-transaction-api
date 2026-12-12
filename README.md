# my-transaction-api

This is an API service to provide a user access to transaction data.

Transactions arrive on Kafka topics, one per source (POS, EFT and debit orders). They are validated and stored in
Postgres, and a REST API returns a client's transactions. Metrics, traces and logs go to Grafana.

```
POS system          ──► pos-transactions          ─┐
EFT system          ──► eft-transactions          ─┼──► my-transaction-api ──► Postgres ──► REST API
Debit order system  ──► debit-order-transactions  ─┘           │
                                                               ├──► <topic>-dlt (rejected messages)
                                                               └──► Grafana (metrics, traces, logs)
```

## Tech stack

- Java 25, Spring Boot 4.2, Maven (through the included wrapper)
- Postgres 19 with Flyway migrations, Spring Data JPA
- Apache Kafka 4.4 (KRaft, no ZooKeeper) with Spring Kafka
- springdoc-openapi (Swagger UI)
- OpenTelemetry, Micrometer and Grafana otel-lgtm (Grafana, Prometheus, Loki, Tempo)
- JUnit 5, Testcontainers, Awaitility
- GitHub Actions, Dependabot, SpotBugs + FindSecBugs, OSV-Scanner, gitleaks

## Getting started

You need **Java 25** and **Docker** (Docker Desktop on Windows or macOS).

```bash
./mvnw spring-boot:run        # Windows: mvnw.cmd spring-boot:run
```

Spring Boot starts the containers in `compose.yaml` for you (Postgres, Kafka, Kafka UI and Grafana) and connects to
them. If some of them are already running, it doesn't start the rest, so start them all yourself:

```bash
docker compose up -d
```

Flyway creates the tables on the first start. The app then runs on http://localhost:8080.

| Tool | Link | Use it to |
|---|---|---|
| Swagger UI | http://localhost:8080/swagger-ui.html | Try the API |
| Kafka UI | http://localhost:8091 | Post messages to the topics and see rejected ones |
| Grafana | http://localhost:3000/d/my-transaction-api | See the app's dashboard, logs and traces |
| Actuator | http://localhost:8080/actuator/health | Check health and metrics |

None of these need a login. **The API has no authentication yet**, so don't expose it outside your machine.

Postgres gets a random host port each time it starts. To run SQL against it:

```bash
docker compose exec postgres psql -U myuser -d mydatabase -c "SELECT * FROM transactions ORDER BY id"
```

## Sending transactions

Post a JSON message to one of the topics, for example from Kafka UI (**Topics** → topic → **Produce Message**), or from
any client on `localhost:9092`:

```json
{
  "reference": "POS-000123",
  "clientId": 10000001,
  "amount": 250.75,
  "transactionDate": "2026-12-10T09:00:00Z",
  "currencyCode": "ZAR",
  "transactionType": "DEBIT",
  "description": "Checkers Sandton",
  "merchantReference": "INV-2026-0042",
  "mcc": "5411"
}
```

| Field | Rule |
|---|---|
| `reference` | Required, up to 100 characters, unique across all topics |
| `clientId` | Required, 8 digits |
| `amount` | Required, positive, up to 4 decimals |
| `transactionDate` | Required, ISO-8601 date and time with a time zone |
| `currencyCode` | Required, 3 capital letters (ISO 4217, such as `ZAR`) |
| `transactionType` | Required, `DEBIT` or `CREDIT` |
| `description` | Optional, up to 255 characters, such as the merchant or payment narrative |
| `merchantReference` | Optional, up to 100 characters: the merchant's own reference, such as an invoice or order number |
| `mcc` | Optional, 4 digits: the merchant category code that card payments carry, such as `5411` for supermarkets. Used to categorise the transaction. Anything else is ignored, not rejected |

What happens to a message:

- **Valid:** it is saved. The topic decides the source (`POS`, `EFT` or `DEBIT_ORDER`), so the message has no `source`
  field. A `source` field in a message is ignored.
- **Categorised:** the transaction gets a category (see [Categories](#categories)).
- **Duplicate `reference`:** it is ignored, so a message delivered twice is saved once.
- **Invalid JSON or values:** it is moved to the topic's dead-letter topic, such as `pos-transactions-dlt`. The valid
  messages next to it are still saved.
- **An `mcc` that isn't 4 digits:** the `mcc` is ignored and a warning is logged, but the transaction is still saved.
  It is categorised by its description if a rule matches, and is otherwise Uncategorised.
- **Refused by the database** (for example, text Postgres can't store): only that message is dead-lettered.
- **Other errors**, such as the database being down: the batch is retried 3 times, one second apart, then dead-lettered.

## API

| Method | Path | Returns |
|---|---|---|
| `GET` | `/api/clients/{clientId}/transactions` | The client's transactions, newest first. `400` if `clientId` isn't 8 digits |
| `GET` | `/api/categories` | All categories, by name |

```json
[
  {
    "id": 42,
    "reference": "POS-000123",
    "clientId": 10000001,
    "source": "POS",
    "amount": 250.7500,
    "transactionDate": "2026-12-10T09:00:00Z",
    "currencyCode": "ZAR",
    "transactionType": "DEBIT",
    "description": "Checkers Sandton",
    "merchantReference": "INV-2026-0042",
    "mcc": "5411",
    "category": { "code": "GROCERIES", "name": "Groceries" }
  }
]
```

The full description is in Swagger UI, and as JSON at http://localhost:8080/v3/api-docs.

A [Bruno](https://www.usebruno.com/) collection is in `bruno/`. Open the folder in Bruno and pick the **local**
environment.

## Categories

Every transaction gets a category, such as Groceries or Transport, when it is saved. The rules are in the
`category_rules` table, and each transaction records the rule that chose its category (`category_rule_id`).

There are two kinds of rule, tried in this order:

1. **Description rules** match the transaction's `description`, ignoring case: `DESCRIPTION_STARTS_WITH` (such as
   `CHECKERS`) or `DESCRIPTION_CONTAINS` (such as `NETFLIX`). If several match, the **longest pattern** wins.
2. **MCC rules** match the `mcc` against one code or a range (`5411`, or `3000`-`3299` for airlines). If several match,
   the **narrowest range** wins.

If nothing matches, or the message has neither a description nor an MCC, the transaction is **Uncategorised**.

This lets a description rule override a broad MCC. For example, `UBER EATS` is registered with the taxi MCC, but the
description rule `UBER EATS` makes it Eating out. For a merchant that sells many kinds of goods, leave it to the MCC.

- **Rules are loaded once, when the app starts,** into memory, so categorising adds almost nothing to each save.
  To change the rules, add a migration (see Database) and deploy.
- **Existing transactions are not re-categorised** when rules change. Only transactions saved afterwards use the new
  rules, and `category_rule_id` shows which rule each one used.
- **Starter rules** (60 MCC rules and 46 description rules for South African merchants) are in
  `V4__create_categories_and_rules.sql`. They are examples to change.
- **Metrics:** `transactions.categorised`, tagged `matched_by` (`description`, `mcc` or `none`), is on the Grafana
  dashboard, along with a count of uncategorised transactions. A lot of `none` means rules are missing.

## Configuration

Settings are in `src/main/resources/application.yml`. Each topic maps to the source saved with its transactions:

```yaml
app:
  kafka:
    topics:
      pos-transactions: POS
      eft-transactions: EFT
      debit-order-transactions: DEBIT_ORDER
```

To add a source, add a line and restart. The app creates the topic and its `-dlt` topic, and starts listening to it.
Any setting can also be overridden with an environment variable, such as `SPRING_KAFKA_BOOTSTRAP_SERVERS`.

The settings that decide how fast messages are saved are described under [Throughput](#throughput).

## Throughput

Messages are saved in **batches**, in parallel:

- **Batching:** the listener receives up to `spring.kafka.consumer.max-poll-records` messages (500) at once, checks each
  one, and saves the valid ones with a single SQL statement and a single commit. The cost of a database round trip and a
  commit is paid once per batch, not once per message. This is by far the biggest gain.
- **Partitions:** each topic and each `-dlt` topic is created with `app.kafka.partitions` partitions (3). A partition is
  read by one consumer thread at a time, so partitions set how much work can happen in parallel. The `-dlt` topics need
  as many partitions as their topics. If a topic already exists with fewer, the app adds partitions at start-up. Kafka
  never removes partitions, so lowering the setting later has no effect.
- **Concurrency:** `spring.kafka.listener.concurrency` (3) is the number of consumer threads. More threads than
  partitions would sit idle.

Measured on a laptop (12 cores), with Postgres, Kafka and the app all on the same machine, using messages that are
spread over the three topics, are categorised, and include 2% repeated references:

| | Messages per second | 1,000,000 messages take |
|---|---|---|
| One message per insert, 1 partition, 1 thread (before) | about 180 | about 90 minutes |
| Batches of up to 500, 3 partitions per topic, 3 threads | about 10,000 to 14,000 | about 70 to 100 seconds |

Real hardware, a separate database server and your message sizes will change the numbers, so run the load test where it
matters. Keep these points in mind:

- **The batch size is a ceiling, not a delay.** Kafka hands over whatever has arrived, up to 500. At a trickle each batch
  is one or a few messages, so there's no added latency.
- **Messages can be saved out of order.** Batches from different partitions are saved in parallel, and messages have no
  key. A transaction's `reference` makes saving safe to repeat, but nothing here guarantees order. If one client's
  transactions must be processed in order, the producer has to use the `clientId` as the message key, so they share a
  partition.
- **The database is the limit.** The app can read faster than one Postgres server can write. More threads help only
  while the database has spare capacity.
- **Don't change a topic's partitions casually in production.** Adding partitions changes which partition a keyed
  message goes to.

### Load test

`ThroughputLoadTest` sends messages to throwaway Postgres and Kafka containers and times how long until they are all
saved. It is off by default, so it doesn't slow the normal build. Your own database and topics aren't touched.

```bash
./mvnw test -Dtest=ThroughputLoadTest -DloadTest=true -DloadTest.messages=200000
```

It prints the throughput and the batch sizes, and writes them to `target/load-test-result.txt`. To compare settings,
pass them on the command line, for example `-Dspring.kafka.listener.concurrency=1` or
`-Dspring.kafka.consumer.max-poll-records=1000`. Results vary by about 20% between runs on a laptop, so repeat a run
before drawing conclusions.

## Database

Flyway runs the migrations in `src/main/resources/db/migration` when the app starts. Hibernate then checks that the
entities match the tables (`ddl-auto: validate`); it never changes the schema itself. To change the schema, add a new
`V<n>__description.sql` file. Never edit a migration that has already run.

The `transactions` table also enforces the rules above with constraints, so bad data can't get in another way.

## Observability

- **Grafana dashboard** (http://localhost:3000/d/my-transaction-api): messages saved, duplicate and rejected per
  source, save time, API requests and response times, and warning and error logs.
- **Explore** (http://localhost:3000/explore): search logs in Loki, metrics in Prometheus and traces in Tempo. A trace
  follows a message from Kafka to the database, and log lines link to their trace.
- **Custom metrics:** `transactions.consumed` (tagged with `result`, `reason` and `source`), `transactions.save` (time to
  save one batch), `transactions.batch.size` (transactions per batch) and `transactions.categorised`, also at
  http://localhost:8080/actuator/metrics. The dashboard's Throughput row shows transactions saved per second.
- **Logs:** readable in the console, JSON (Elastic Common Schema) in `logs/my-transaction-api.log`.

## Tests

```bash
./mvnw verify
```

This builds the app, runs the tests and runs the security scan. The tests need Docker: Testcontainers starts its own
throwaway Postgres and Kafka, so they don't touch your local data, and Grafana doesn't need to be running.

| Test | Covers |
|---|---|
| `MyTransactionApiApplicationTests` | The app starts, the migrations run, the table rejects invalid rows |
| `TransactionControllerTests` | The endpoint: results, ordering, empty list, invalid client IDs |
| `CategoryMatcherTests` | The category rules: precedence, ranges, case, missing values (no Docker needed) |
| `CategoryControllerTests` | The categories endpoint |
| `TransactionConsumerTests` | Each topic, duplicates across topics, dead-lettering, categorising, bursts that mix valid and invalid messages, a message the database refuses, metrics |
| `TopicPartitionsTests` | Every topic and `-dlt` topic has the configured partitions, and an existing topic gets more |
| `ThroughputLoadTest` | Messages per second. Off by default (see [Load test](#load-test)) |

## CI and security

| Workflow | Runs | Does |
|---|---|---|
| `ci.yml` | Push to `main`, pull requests | Builds, tests and runs SpotBugs + FindSecBugs (`./mvnw verify`) |
| `security.yml` | Push to `main`, pull requests, Mondays | Checks dependencies with OSV-Scanner and git history with gitleaks |

Dependabot opens pull requests each week for updates to the Maven dependencies, the images in `compose.yaml` and the
GitHub Actions. Some versions aren't visible to it and need updating by hand: the scanner images in `security.yml` and
the Testcontainers images in `TestcontainersConfiguration.java`.

## Project layout

```
src/main/java/com/example/mytransactionapi/
├── kafka/            Kafka listener, message, topics and error handling
├── category/         Categories, category rules and the matcher that applies them
├── transaction/      Entity, repository, REST controller and response record
└── observability/    Sends logs to OpenTelemetry
src/main/resources/
├── application.yml
├── db/migration/     Flyway migrations
└── logback-spring.xml
src/test/java/        Integration tests (Testcontainers)
grafana/              Dashboard provisioned into Grafana
bruno/                Bruno API collection
compose.yaml          Local Postgres, Kafka, Kafka UI and Grafana
```
