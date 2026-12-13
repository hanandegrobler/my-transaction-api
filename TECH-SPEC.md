# my-transaction-api: technical specification

The full description of the service. For a short introduction, see [README.md](README.md).

Transactions arrive on Kafka topics, one per source (POS, EFT and debit orders). They are validated, categorised
(Groceries, Fuel ...) and saved to Postgres in batches. A REST API returns a client's transactions and insights about
them: spending by category, month by month, subscriptions and unusual payments. Keycloak logs people in, every
connection uses TLS, and metrics, traces and logs go to Grafana.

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
- Spring Security as an OAuth 2.0 resource server, with Keycloak 26 issuing the tokens
- springdoc-openapi (Swagger UI)
- OpenTelemetry, Micrometer and Grafana otel-lgtm (Grafana, Prometheus, Loki, Tempo)
- JUnit 5, Testcontainers, Awaitility
- GitHub Actions, Dependabot, SpotBugs + FindSecBugs, OSV-Scanner, gitleaks

## Getting started

You need **Java 25** and **Docker** (Docker Desktop on Windows or macOS).

Every connection uses TLS, so create the local certificates once (Git Bash on Windows; needs OpenSSL, which comes with
Git for Windows). They go in `certs/`, which git ignores:

```bash
./scripts/generate-certs.sh
```

To stop your browser warning about https://localhost:8443 and https://localhost:8543, trust the local certificate
authority it creates, once, for your Windows user: `certutil -user -addstore Root certs\ca.crt`.

```bash
./mvnw spring-boot:run        # Windows: mvnw.cmd spring-boot:run
```

Spring Boot starts the containers in `compose.yaml` for you (Postgres, Kafka, Kafka UI, Keycloak and Grafana) and connects to
them. If some of them are already running, it doesn't start the rest, so start them all yourself:

```bash
docker compose up -d
```

Flyway creates the tables on the first start. The app then runs on https://localhost:8443.

| Tool | Link | Use it to |
|---|---|---|
| Swagger UI | https://localhost:8443/swagger-ui.html | Try the API: **Authorize** first (see [Security](#security)) |
| Keycloak | https://localhost:8543 | Manage users and roles (admin / admin) |
| Kafka UI | http://localhost:8091 | Post messages to the topics and see rejected ones |
| Grafana | http://localhost:3000/d/my-transaction-api | See the app's dashboard, logs and traces |
| Actuator | https://localhost:8443/actuator/health | Check health (status open; details and metrics need the support role) |

The API needs a token from Keycloak (see [Security](#security)), and Kafka only accepts clients with a certificate from
the local CA. Kafka UI and Grafana have no login yet, so don't expose them outside your machine.

Postgres gets a random host port each time it starts. To run SQL against it:

```bash
docker compose exec postgres psql -U myuser -d mydatabase -c "SELECT * FROM transactions ORDER BY id"
```

## Sending transactions

Post a JSON message to one of the topics, for example from Kafka UI (**Topics** → topic → **Produce Message**). Other
clients connect to `localhost:9092` over TLS, with a client certificate from the local CA (such as
`certs/app-kafka-client.crt` and `certs/app-kafka-client.key`):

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
| `GET` | `/api/clients/{clientId}/transactions` | One page of the client's transactions, filtered and sorted (below) |
| `GET` | `/api/transactions/{id}` | One transaction, and the rule that chose its category |
| `GET` | `/api/clients/{clientId}/summary` | Money in, money out and counts for a period, per currency |
| `GET` | `/api/clients/{clientId}/spending-by-category` | Spending per category for a period, with each category's share |
| `GET` | `/api/clients/{clientId}/monthly` | Money in and out per month, for up to 36 months |
| `GET` | `/api/clients/{clientId}/spending-comparison` | A month's spending per category against the month before |
| `GET` | `/api/clients/{clientId}/top-merchants` | The merchants the client spent most at |
| `GET` | `/api/clients/{clientId}/recurring` | Payments that repeat about once a month, such as subscriptions |
| `GET` | `/api/clients/{clientId}/unusual` | Payments far above what the client usually pays in that category |
| `GET` | `/api/insights/uncategorised` | The most common merchants no category rule matched, across all clients |
| `GET` | `/api/categories` | All categories, by name |

These rules apply to every endpoint:

- **Dates are days in South African time.** `from` and `to` (`yyyy-MM-dd`, both inclusive) are whole days in
  `Africa/Johannesburg`, so a payment at 00:30 on 1 March counts in March, even though it is still 28 February in UTC.
  The zone is `app.api.time-zone`.
- **Money in is `CREDIT`, money out is `DEBIT`.**
- **Currencies are never added together.** Totals come in one block per currency.
- **Errors say what was wrong.** They are [problem details](https://www.rfc-editor.org/rfc/rfc9457) JSON: `400` with
  a `detail` such as `'size' must be at most 200`, and `404` for an unknown transaction. A `clientId` must be 8 digits.

### Transactions

`GET /api/clients/{clientId}/transactions` takes these optional parameters, combined with AND:

| Parameter | Example | Keeps |
|---|---|---|
| `from`, `to` | `2026-11-01` | Transactions on these days |
| `type` | `debit` | `debit` or `credit` |
| `currency` | `ZAR` | One currency |
| `source` | `POS` | One source: `POS`, `EFT` or `DEBIT_ORDER` |
| `category` | `groceries` | One category code (see `/api/categories`) |
| `minAmount`, `maxAmount` | `100` | Amounts in this range, inclusive |
| `q` | `checkers` | Text in the description or merchant reference, ignoring case (at least 2 characters) |
| `sort`, `direction` | `amount`, `asc` | Sort by `date` (default) or `amount`, `desc` (default) or `asc` |
| `page`, `size` | `0`, `50` | Page number from 0, and up to 200 per page (default 50) |

```json
{
  "items": [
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
  ],
  "page": 0,
  "size": 50,
  "totalItems": 1,
  "totalPages": 1
}
```

`GET /api/transactions/{id}` returns the same transaction fields, and says why it has its category:

```json
{
  "transaction": { "id": 42, "reference": "POS-000123", "...": "..." },
  "categorisation": {
    "matchedBy": "DESCRIPTION",
    "rule": { "id": 7, "matchType": "DESCRIPTION_STARTS_WITH", "pattern": "CHECKERS", "mccFrom": null, "mccTo": null },
    "explanation": "The description starts with \"CHECKERS\""
  }
}
```

`matchedBy` is `DESCRIPTION`, `MCC` or `NONE`. With `NONE` the rule is `null`, and the explanation says whether no rule
matched or the rule has since been deleted.

### Summary

`GET /api/clients/{clientId}/summary?from=2026-11-01&to=2026-11-30`. Without `from` and `to`, it covers the current
month so far.

```json
{
  "clientId": 10000001,
  "from": "2026-11-01",
  "to": "2026-11-30",
  "timeZone": "Africa/Johannesburg",
  "currencies": [
    {
      "currency": "ZAR",
      "moneyIn": 30000.0000,
      "moneyOut": 1450.7500,
      "net": 28549.2500,
      "transactionCount": 4,
      "moneyInCount": 1,
      "moneyOutCount": 3,
      "averageMoneyOut": 483.58,
      "largestMoneyOut": 900.5000,
      "uncategorisedCount": 1
    }
  ]
}
```

`currencies` is empty if the client has no transactions in the period.

### Spending by category

`GET /api/clients/{clientId}/spending-by-category?from=2026-11-01&to=2026-11-30` (default: the current month so far).
Spending is `DEBIT` transactions. Categories are biggest first, and `share` is the percentage of the currency's total,
to 1 decimal.

```json
{
  "clientId": 10000001,
  "from": "2026-11-01",
  "to": "2026-11-30",
  "timeZone": "Africa/Johannesburg",
  "currencies": [
    {
      "currency": "ZAR",
      "total": 1000.0000,
      "count": 3,
      "categories": [
        { "code": "FUEL", "name": "Fuel", "amount": 600.0000, "count": 1, "share": 60.0 },
        { "code": "GROCERIES", "name": "Groceries", "amount": 400.0000, "count": 2, "share": 40.0 }
      ]
    }
  ]
}
```

### Monthly

`GET /api/clients/{clientId}/monthly?months=12&to=2026-11` gives money in and out for each of the `months` months
(1 to 36, default 12) up to and including `to` (`yyyy-MM`, default the current month). Every month is listed, with
zeros for months without transactions, so the list can be charted as it is. The averages are over all the months
asked for.

```json
{
  "clientId": 10000001,
  "from": "2026-09",
  "to": "2026-11",
  "timeZone": "Africa/Johannesburg",
  "currencies": [
    {
      "currency": "ZAR",
      "averageMoneyIn": 333.33,
      "averageMoneyOut": 83.33,
      "months": [
        { "month": "2026-09", "moneyIn": 1000.0000, "moneyOut": 200.0000, "net": 800.0000, "transactionCount": 2 },
        { "month": "2026-10", "moneyIn": 0, "moneyOut": 0, "net": 0, "transactionCount": 0 },
        { "month": "2026-11", "moneyIn": 0, "moneyOut": 50.0000, "net": -50.0000, "transactionCount": 1 }
      ]
    }
  ]
}
```

### Spending comparison

`GET /api/clients/{clientId}/spending-comparison?month=2026-11` compares a month's spending (default: the current
month) with the month before, in total and per category. Categories are biggest change first, up or down.
`changePercent` is to 1 decimal, and `null` when nothing was spent in the previous period.

A past month is compared whole with the whole month before. **The current month is compared with the same days of
the month before**: on 12 December, 1 to 12 December against 1 to 12 November, so a month that is half over doesn't
look like a drop in spending. `thisPeriod` and `previousPeriod` show the days used.

```json
{
  "clientId": 10000001,
  "month": "2026-11",
  "timeZone": "Africa/Johannesburg",
  "thisPeriod": { "from": "2026-11-01", "to": "2026-11-30" },
  "previousPeriod": { "from": "2026-10-01", "to": "2026-10-31" },
  "currencies": [
    {
      "currency": "ZAR",
      "thisPeriod": 1150.0000,
      "previousPeriod": 900.0000,
      "change": 250.0000,
      "changePercent": 27.8,
      "categories": [
        { "code": "EATING_OUT", "name": "Eating out", "thisPeriod": 150.0000, "previousPeriod": 0,
          "change": 150.0000, "changePercent": null },
        { "code": "GROCERIES", "name": "Groceries", "thisPeriod": 500.0000, "previousPeriod": 400.0000,
          "change": 100.0000, "changePercent": 25.0 }
      ]
    }
  ]
}
```

### Merchants

There is no merchant column, so the next endpoints work the merchant out from the description: numbers and the symbols
`# * / -` are removed, spaces are collapsed and the result is in capitals. `Uber Eats 1234` and `UBER EATS #5678` are
both `UBER EATS`. Transactions without a description have no merchant and are left out.

`GET /api/clients/{clientId}/top-merchants?from=&to=&limit=10` lists the merchants the client spent most at, per
currency (`limit` 1 to 50 per currency). Each has its `total`, `count`, `average`, `lastPaid` day, and the `category`
of the latest payment.

### Recurring payments

`GET /api/clients/{clientId}/recurring` finds payments that repeat about once a month, such as subscriptions and debit
orders, in the last 6 months. A merchant's payments are recurring when, after leaving out those more than 10% away from
the typical (median) amount:

- they fall in at least 3 different months, and
- there are at most 1.5 a month on average, so a coffee bought most days at the same price isn't mistaken for a
  subscription.

A payment not seen for 40 days is no longer `active`. `activeMonthlyTotal` adds up the active ones: what the client
is committed to each month.

```json
{
  "clientId": 10000001,
  "from": "2026-06-12",
  "to": "2026-12-12",
  "timeZone": "Africa/Johannesburg",
  "currencies": [
    {
      "currency": "ZAR",
      "activeMonthlyTotal": 199.0000,
      "payments": [
        { "merchant": "VIRGIN ACTIVE", "category": { "code": "HEALTH", "name": "Health" }, "typicalAmount": 550.0000,
          "lastAmount": 550.0000, "monthsSeen": 3, "timesPaid": 3, "firstPaid": "2026-07-12", "lastPaid": "2026-09-12",
          "nextExpected": "2026-10-12", "active": false },
        { "merchant": "NETFLIX.COM", "category": { "code": "ENTERTAINMENT", "name": "Entertainment" },
          "typicalAmount": 199.0000, "lastAmount": 199.0000, "monthsSeen": 4, "timesPaid": 4,
          "firstPaid": "2026-08-12", "lastPaid": "2026-11-12", "nextExpected": "2026-12-12", "active": true }
      ]
    }
  ]
}
```

### Unusual payments

`GET /api/clients/{clientId}/unusual?from=&to=&limit=50` lists payments in the period (default: the current month so
far) that are more than 3 times the client's typical (median) payment in the same category and currency. The typical
amount comes from the 6 months up to the end of the period (`historyFrom` says from when), and needs at least 5
payments in the category, so a category the client rarely uses is never flagged. Uncategorised payments are left out,
because they have nothing in common. Most unusual first.

```json
{
  "clientId": 10000001,
  "from": "2026-06-01",
  "to": "2026-06-30",
  "timeZone": "Africa/Johannesburg",
  "factor": 3,
  "historyFrom": "2026-01-01",
  "transactions": [
    { "id": 812, "reference": "POS-000812", "transactionDate": "2026-06-20T08:00:00Z",
      "description": "Shell Ultra City", "amount": 2000.0000, "currency": "ZAR",
      "category": { "code": "FUEL", "name": "Fuel" }, "typicalAmount": 570.0000, "timesTypical": 3.5, "basedOn": 8 }
  ]
}
```

### Uncategorised merchants

`GET /api/insights/uncategorised?from=&to=&limit=20` is for the people who maintain the category rules, not for
clients. It counts the transactions no rule matched, across all clients, and lists their merchants, most common first:
the rules most worth adding. `mccs` are the merchant category codes they came with (up to 5), which may suggest a
missing MCC rule. `withoutDescription` counts the ones no description rule could ever match.

```json
{
  "from": "2026-12-01",
  "to": "2026-12-12",
  "timeZone": "Africa/Johannesburg",
  "uncategorisedCount": 4,
  "withoutDescription": 1,
  "descriptions": [
    { "merchant": "MYSTERY SHOP", "example": "MYSTERY SHOP 001", "count": 2, "clientCount": 2,
      "mccs": ["1234", "1235"], "lastSeen": "2026-12-03" }
  ]
}
```

The thresholds are settings:

```yaml
app:
  insights:
    recurring:
      lookback-months: 6
      min-months: 3
      amount-tolerance: 0.10
      lapsed-after-days: 40
    unusual:
      factor: 3
      history-months: 6
      min-history: 5
```

The full description is in Swagger UI, and as JSON at https://localhost:8443/v3/api-docs.

A [Bruno](https://www.usebruno.com/) collection is in `bruno/`. Open the folder in Bruno and pick the **local**
environment. Bruno must trust the local CA to reach the HTTPS addresses: in its preferences, add `certs/ca.crt` as a
custom CA certificate.

`docs/customer-view.html` shows what an app could build from these endpoints: a customer's "My money" screen, with
sample data. Open it in a browser; **Show the API calls** shows the request and JSON behind each part.

## Security

The API is an OAuth 2.0 resource server. Every request needs an access token from Keycloak, sent as
`Authorization: Bearer <token>`. The API checks the token's signature against Keycloak's public keys (fetched once and
cached, so a request never waits for Keycloak), its expiry, its issuer and its audience (`transactions-api`). It never
sees a password.

| Who | Keycloak role | May read |
|---|---|---|
| Customers | `customer` | Only their own client: the `client_number` in their token. Another client's transaction gets `404`, as if it didn't exist |
| Support staff and other systems | `support` | Any client, and the actuator metrics and health details |
| People who maintain the category rules | `rules-admin` | `/api/insights/uncategorised` |
| Anyone with a valid token | | `/api/categories` |
| Anyone, without a token | | `/actuator/health` (UP or DOWN only), `/actuator/info`, Swagger UI and `/v3/api-docs` |

Anything else is refused. No token, or an invalid one, gets `401`; the wrong role gets `403`.

The rules are checked twice: by path in `SecurityConfig`, and by `@PreAuthorize` on each controller method (the client
rule through the `clientAccess` bean). Both must allow a request. `MethodSecurityTests` fails the build if an endpoint
has no `@PreAuthorize`.

**Getting a token.** Keycloak runs from `compose.yaml` on port 8543 (HTTPS) and imports its realm from
`keycloak/my-transaction-api-realm.json` on first start: the roles, the clients and these test users (username =
password):

| User | Role | Client number |
|---|---|---|
| `customer1` | `customer` | 10000001 |
| `customer2` | `customer` | 10000002 |
| `support1` | `support` | |
| `admin1` | `support`, `rules-admin` | |

- **People** log in on Keycloak's own page (authorization code with PKCE, client `transactions-web`). In Swagger UI,
  click **Authorize**, then **Authorize** again in the dialog. In Bruno, the collection does it for every request.
- **Other systems** use client credentials (client `transactions-system`, secret `local-only-secret`, role `support`):

  ```bash
  curl -s --cacert certs/ca.crt -d grant_type=client_credentials -d client_id=transactions-system \
    -d client_secret=local-only-secret https://localhost:8543/realms/my-transaction-api/protocol/openid-connect/token
  ```

  On Windows, Git Bash's curl also needs `--ssl-no-revoke`: the local CA publishes no revocation list.

A customer's client number is a user attribute that only a Keycloak administrator can change, so customers can't
give themselves access to another client. Tokens last 5 minutes.

The passwords, the client secret and the admin login are for local use only. The realm is imported only when it doesn't
exist yet: after changing the realm file, recreate the container (`docker compose rm -sf keycloak`).

### Transport security (TLS)

Every connection the app makes or accepts is encrypted, with certificates from a local certificate authority
(`scripts/generate-certs.sh`, into the git-ignored `certs/`):

| Connection | How |
|---|---|
| Clients to the API | HTTPS only, on 8443, TLS 1.3 or 1.2 (`application-local.yml`) |
| Browser and app to Keycloak | HTTPS only, on 8543. The app fetches Keycloak's signing keys trusting only the local CA |
| App to Postgres | TLS, `sslmode=verify-full`: the server's certificate must come from the local CA and name the host. Postgres refuses connections without TLS from outside its container |
| App and Kafka UI to Kafka | Mutual TLS: the broker shows its certificate, and only accepts clients with their own certificate from the local CA |

Kafka UI (8091) and Grafana (3000) stay plain HTTP, reachable from this machine only.

Tests use plain connections to their containers, except `HttpsTests`, which checks the app over real HTTPS with a
throwaway certificate.

**Antivirus that scans HTTPS** (Avast and AVG Web Shield, for example) replaces every certificate with its own, even
on localhost. The app then refuses Kafka and Keycloak, and `HttpsTests` fails. Excluding `java.exe` isn't enough:
turn HTTPS scanning off (in Avast: Settings → Protection → Web Shield).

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

The API's settings:

```yaml
app:
  api:
    time-zone: Africa/Johannesburg   # the zone that from and to are read in
    default-page-size: 50
    max-page-size: 200
```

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

Every client endpoint filters on `client_id` and a date range, so `ix_transactions_client_date` indexes
`(client_id, transaction_date DESC)`. With a million rows, a page of transactions or a month's summary takes under
1 ms. Without the index, each request would read the whole table. The index costs the Kafka inserts little: the
200,000-message load test ran at 10,296 messages per second with it, within the range measured without it.

`/api/insights/uncategorised` looks at one category across all clients, so `ix_transactions_category_date` indexes
`(category_id, transaction_date)`. It replaced the plain `category_id` index, so there are no more indexes to keep up
than before. With a million rows, a month's uncategorised merchants take about 20 ms.

## Observability

- **Grafana dashboard** (http://localhost:3000/d/my-transaction-api): messages saved, duplicate and rejected per
  source, save time, API requests and response times, and warning and error logs.
- **Explore** (http://localhost:3000/explore): search logs in Loki, metrics in Prometheus and traces in Tempo. A trace
  follows a message from Kafka to the database, and log lines link to their trace.
- **Custom metrics:** `transactions.consumed` (tagged with `result`, `reason` and `source`), `transactions.save` (time to
  save one batch), `transactions.batch.size` (transactions per batch) and `transactions.categorised`, also at
  https://localhost:8443/actuator/metrics. The dashboard's Throughput row shows transactions saved per second.
- **Logs:** readable in the console, JSON (Elastic Common Schema) in `logs/my-transaction-api.log`.

## Tests

```bash
./mvnw verify
```

This builds the app, runs the tests and runs the security scan. The tests need Docker: Testcontainers starts its own
throwaway Postgres, Kafka and Keycloak, so they don't touch your local data, and Grafana doesn't need to be running.
Keycloak takes about a minute to start, which most of the test run's start-up time is.

Most tests are about what the API returns, not who may call it, so their requests carry a test token with the
`support` and `rules-admin` roles (`TestSecurityConfiguration`). The security tests send their own tokens.

| Test | Covers |
|---|---|
| `MyTransactionApiApplicationTests` | The app starts, the migrations run, the table rejects invalid rows |
| `TransactionControllerTests` | The transaction endpoints: each filter, days in Johannesburg time, sorting, paging, search text with `%` and `_`, bad parameters, why a transaction has its category, unknown IDs |
| `ClientInsightsControllerTests` | The summary, spending by category, monthly totals and the month comparison: totals per currency, shares, empty months, month edges in Johannesburg time, defaults, bad requests |
| `SpendingInsightsTests` | Which days a comparison uses, including month ends, and how percentages are rounded (no Docker needed) |
| `PaymentPatternsTests` | Top merchants, recurring payments (not habits or varying amounts, lapsed ones), unusual payments (not without enough history), uncategorised merchants across clients, bad limits |
| `RecurringPaymentsTests` | The recurring rules: minimum months, tolerance, at most about once a month, lapsing, medians (no Docker needed) |
| `CategoryMatcherTests` | The category rules: precedence, ranges, case, missing values (no Docker needed) |
| `CategoryControllerTests` | The categories endpoint |
| `TransactionConsumerTests` | Each topic, duplicates across topics, dead-lettering, categorising, bursts that mix valid and invalid messages, a message the database refuses, metrics |
| `TopicPartitionsTests` | Every topic and `-dlt` topic has the configured partitions, and an existing topic gets more |
| `SecurityRulesTests` | Who may call what, with test tokens: no token, customers (own client only, other clients' transactions hidden), support, rules admins, open endpoints, health details only for support, unknown paths |
| `MethodSecurityTests` | The `@PreAuthorize` rules refuse on their own, without the URL rules, and every endpoint has one |
| `HttpsTests` | The app over real HTTPS: TLS 1.3 and 1.2, an untrusted certificate refused, no plain HTTP |
| `KeycloakLoginTests` | Real Keycloak tokens: a customer and an admin log in through the login page (with PKCE), a system uses client credentials, a tampered token and a wrong password are refused |
| `KeycloakRolesConverterTests` | Keycloak realm roles become Spring roles, and Keycloak's own roles are ignored (no Docker needed) |
| `ThroughputLoadTest` | Messages per second. Off by default (see [Load test](#load-test)) |

## CI and security

| Workflow | Runs | Does |
|---|---|---|
| `ci.yml` | Push to `main` or `develop`, pull requests | Builds, tests, runs SpotBugs + FindSecBugs and checks the formatting (`./mvnw verify`) |
| `security.yml` | Push to `main` or `develop`, pull requests, Mondays | Checks dependencies with OSV-Scanner and git history with gitleaks |

The code is formatted with [Spotless](https://github.com/diffplug/spotless) and Palantir Java Format, and
`./mvnw verify` fails if a file isn't. Run `./mvnw spotless:apply` before committing to fix it.
`.git-blame-ignore-revs` makes `git blame` skip the commit that first formatted everything.

Dependabot opens pull requests each week for updates to the Maven dependencies, the images in `compose.yaml` and the
GitHub Actions. Some versions aren't visible to it and need updating by hand: the scanner images in `security.yml` and
the Testcontainers images in `TestcontainersConfiguration.java`.

## Project layout

```
src/main/java/com/bankhanande/mytransactionapi/
├── kafka/            Kafka listener, message, topics and error handling
├── category/         Categories, category rules and the matcher that applies them
├── transaction/      Transactions: the entity, saving them in batches, and the search and details endpoints
├── insights/         Figures worked out over transactions: summaries, spending, merchants, recurring and unusual payments
├── api/              API settings, date periods, pages and request parameter checks
├── security/         Access rules, Keycloak roles and the Swagger UI login
└── observability/    Sends logs to OpenTelemetry

category/, transaction/ and insights/ are each split the same way:
  controller/        the endpoints
  dto/               what the endpoints return; records used by one response are nested inside it
  model/             JPA entities and enums
  repository/        database access (Spring Data JPA, or SQL through JdbcClient)
  service/           logic that is not database access: category matching, spending and recurring payments
  config/            settings (@ConfigurationProperties) and beans

src/main/resources/
├── application.yml          Settings for every environment
├── application-local.yml    Local development (the default profile): TLS with the certificates in certs/
├── db/migration/            Flyway migrations
└── logback-spring.xml
src/test/java/        Integration tests (Testcontainers)
grafana/              Dashboard provisioned into Grafana
bruno/                Bruno API collection
keycloak/             Keycloak realm: roles, clients and test users
scripts/              generate-certs.sh: the local CA and certificates for TLS
postgres/             require-tls.sh: Postgres refuses connections without TLS
docs/                 customer-view.html: what an app could build from the API
compose.yaml          Local Postgres, Kafka, Kafka UI, Keycloak and Grafana
```
