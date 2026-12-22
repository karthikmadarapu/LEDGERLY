# Ledgerly

**A double-entry ledger and transfer API, the core of how a bank moves money.**

Ledgerly records every movement of money as a balanced pair of debit and credit entries. A transfer that is retried moves money only once, and transfers that run at the same time can never overspend an account. By the end of the build, anyone can log in, send money and check for themselves that the books balance.

> ⚠️ **Demo money only.** Ledgerly is a learning and portfolio project. It does not handle real funds. Handling real money would need licensing and compliance work that is outside this project's scope.

---

## Why this project exists

Banks are judged on one thing above all: **the money is always right.** Ledgerly is built around the three guarantees that make that true:

| Guarantee | What it means | How Ledgerly enforces it |
|---|---|---|
| **Books always balance** | Every transfer is one debit and one credit of the same amount. Total debits always equal total credits. | Double-entry ledger. Balances are calculated from entries, not stored. Entries can't be updated or deleted, and mistakes are fixed with reversing transfers. |
| **Money moves once** | If a client retries a request after a timeout or a double-click, the money still moves only once. | An idempotency key is saved in the same database transaction as the transfer, with a unique constraint. Reusing a key with a different amount is rejected. |
| **Money can't go wrong** | Transfers that run at the same time cannot push an account below zero. | PostgreSQL row locks (`SELECT … FOR UPDATE`) taken in a fixed order so two transfers can't deadlock. |

The proof of the last guarantee is the **concurrency test**: 100 simultaneous $10 transfers from a $500 account. Exactly 50 succeed, and the balance ends at exactly $0.

---

## The five-step demo (v1.0 goal)

1. Log in as a demo customer and see two accounts with balances.
2. Send $25 to another customer and get a receipt.
3. Press **"Send the same request again"**. The balance does not change.
4. Try to send more than the balance and get a clear refusal.
5. Log in as the admin and see the debit and credit behind the transfer, with total debits equal to total credits.

---


## Tech stack

| Part | Choice | Why |
|---|---|---|
| Backend | Java 21, Spring Boot 4.1 | One application to build, test and deploy |
| Database | PostgreSQL + Flyway | Transactions, row locks and constraints protect the money |
| Money | `BigDecimal` / `NUMERIC`, CAD only | Exact amounts with no floating-point errors |
| Screens | Thymeleaf + Bootstrap | Served by the same application |
| Login | Spring Security (session-based) | Simple and safe for a server-rendered site |
| Tests | JUnit 5 + Testcontainers | Integration tests run against real PostgreSQL |
| Hosting | Render (app, via Docker) + Neon (database) | Free plans |

---

## Running it locally

**Requirements:** Docker. Java 21 is also needed if you want to run without Docker.

```bash
# Build the image
docker build -t ledgerly .

# Run it against a PostgreSQL database
docker run -p 8080:8080 \
  -e SPRING_DATASOURCE_URL=jdbc:postgresql://<host>:5432/<db> \
  -e SPRING_DATASOURCE_USERNAME=<user> \
  -e SPRING_DATASOURCE_PASSWORD=<password> \
  ledgerly
```

Health check: <http://localhost:8080/actuator/health>

A single-command `docker compose up` 

### Configuration

| Variable | Purpose |
|---|---|
| `SPRING_DATASOURCE_URL` | JDBC URL, e.g. `jdbc:postgresql://host/db?sslmode=require` |
| `SPRING_DATASOURCE_USERNAME` | Database user |
| `SPRING_DATASOURCE_PASSWORD` | Database password (never commit this) |
| `PORT` | HTTP port (default `8080`; Render sets this automatically) |

---

## What a real bank would still need

Ledgerly covers the core of the ledger. A production banking system would also need clearing and settlement between banks, KYC/AML checks, interest and fees, multi-currency support, end-of-day batch processing, regulatory reporting, and the licensing to hold real funds.
