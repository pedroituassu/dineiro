# Dineiro — MVP Specification Document (Spec-Driven Development)

## How to read this document

The document is divided into two major parts:

- **Functional Specification** (Parts I and II): what the system does and the business rules — **with no technology dependency**.
- **Technical Constraints / ADR** (Part III): technical decisions as formal constraints and Architecture Decision Records (ADRs).

The document is also split into **three levels**:

| Level | Where | What it contains | Depends on technology? |
| --- | --- | --- | --- |
| **Product** | Part I (Functional Spec) | What the user can do (capabilities, priorities, observable qualities) | No |
| **Domain** | Part II (Functional Spec) | Business rules, invariants and contracts (formulas, validations, data model, API) | **No** — business rules do not depend on technology; it is possible to swap Spring/React later without changing the domain contract |
| **Implementation** | Part III (Technical Constraints / ADR) | Technology constraints and Architecture Decision Records (ADRs) | Yes |

---

# PART I — FUNCTIONAL SPECIFICATION · PRODUCT LEVEL (what the user can do)

### 1. Overview

#### 1.1. Project Name

**Dineiro**

#### 1.2. Core Problem

Individuals have money fragmented across multiple accounts (banks, physical wallets, crypto, etc.) and recurring financial commitments. Manual control in spreadsheets is prone to errors and does not offer an **automatic future balance projection**. Off-the-shelf apps lock down customization and mobility, and do not let the user choose the interface.

#### 1.3. Unique Value Proposition (UVP)

**"Your money, your rules, your interface."**
Unifies net worth across multiple "wallets", allows entries with flexible origins/destinations, and offers a forecasting engine based on recurring transactions. 100% decoupled back-end with a documented REST API.

#### 1.4. Persona (MVP)

- **Name**: John (initial user).
- **Goal**: Predict future balance for purchase decisions.
- **Pain points**: Forgets recurring entries; doesn't trust fragmented balances.

### 2. Product Requirements (FR)

| ID | What the user can do | Priority | Detailed rules in |
| --- | --- | --- | --- |
| **FR01** | Manage wallets (accounts): create, edit and delete accounts with a **name** (unique), **initial balance**, **currency** and optional **color** (for charts). | Must-have | Domain 4.4, 4.9 |
| **FR02** | Manage counterparties (saved origins/destinations): create, edit and delete external entities for reuse (e.g., "XP Company"). | Should-have | Domain 4.8, 4.9 |
| **FR03** | Add a one-off transaction (income, expense or transfer) with value, type, date (past or future), category and currency; origin and destination can be an **internal wallet** or **free text**. | Must-have | Domain 4.1 |
| **FR04** | Manage categories: create, edit and delete categories (name + color), in unlimited quantity. | Must-have | Domain 4.9 |
| **FR05** | Create recurring transactions with value, type, category, currency, start/end, interval, automatic confirmation and (optional) last day of month; track the projection and confirm/skip occurrences. | Must-have | Domain 4.6, 4.7, 4.9 |
| **FR06** | Query the transaction history (one-off + confirmed) with pagination and filters by date, category, wallet, counterparty and free text. | Should-have | API Contract (6) |
| **FR07** | View the forecast dashboard: line chart of the total balance evolution, from the current day to +X days, in a single base currency; simulate **confirm/skip** occurrences without persisting anything. | Must-have | Domain 4.2, 4.4, 4.5 |
| **FR08** | Use the app without login (local single-user), with the database on the user's machine; the architecture anticipates enabling authentication in the future without breaking the front-end. | Nice-to-have | Implementation 8.5 |

> **Note:** the old FR09 ("Front-end Dependency Injection") was an implementation decision — it was moved to Part III (sections 8.5 and 8.6).

### 3. Non-Functional Requirements (Product Level)

| ID | Requirement | Details |
| :-- | :-- | :-- |
| **NFR01** | **Decoupled Architecture** | The back-end NEVER depends on the front-end. Pure JSON REST API. |
| **NFR02** | **Execution Portability** | The system runs entirely on the user's machine (single-user) or on a server, **without changing the API contract**. (Database/driver details in Part III, sections 8.1 and 8.3.) |
| **NFR03** | **Forecast Performance** | Compute 5 years (1,825 days) with 300 recurring transactions in < 300ms. |
| **NFR04** | **Currency Modeling** | Support different currencies, **without automatic conversion** in the MVP; the exchange rate belongs to the **currency**, not the account; consolidate the total balance in the base currency; display an alert for currencies without a rate. (Domain 4.4.) |
| **NFR05** | **Data Persistence** | Data is not lost when closing the app/tab — persistence lives in the back-end (never in the browser). (Implementation 8.5.) |

> **Note:** the old NFR04 (API documentation) became an implementation constraint — see Part III, section 8.1 (ex-NFR04). NFR01–NFR05 above are renumbered contiguously (SPEC-EDIT).

---

# PART II — FUNCTIONAL SPECIFICATION · DOMAIN LEVEL (business rules and invariants)

> The rules in this part **do not depend on technology**: there is no mention of languages, frameworks or libraries. Swapping the implementation stack does not change this contract.

### 4. Domain Rules

#### 4.1. Transaction Types — Closed Semantics (FR03)

**Fields of a one-off transaction:** `value` (Decimal), `type` (`INCOME`/`EXPENSE`/`TRANSFER`), `date` (any past or future date), `category`, `description` (optional free text, e.g. "August electricity bill" — ADR-012), `currency` (optional; if empty, it inherits the currency of the **source** wallet — in `TRANSFER`, the `value` is always expressed in the currency of the source account), `source` and `destination`.

**Value rule (all types):** the `value` is always a **positive** magnitude — the direction is encoded in the `type` (`INCOME`/`EXPENSE`/`TRANSFER`), never in the sign. A `value <= 0` is refused with HTTP 400 (`INVALID_VALUE`, field `value`).

**Source/Destination logic:**

- The user can select an **Internal Wallet** OR type **Free Text** for the *Source* field. The same applies to the *Destination*.

**Validations (HTTP 400):**

- If `INCOME`: the *Destination* must necessarily be an Internal Wallet.
- If `EXPENSE`: the *Source* must necessarily be internal.
- If `TRANSFER`: both *Source* AND *Destination* must be Internal Wallets and **distinct from each other**.
- On violation, the system will return:

```json
{ "error": "For EXPENSE transactions, the Source must be an internal account.", "field": "sourceAccountId" }
```

```json
{ "error": "For TRANSFER transactions, Source and Destination must be internal and distinct accounts.", "field": "sourceAccountId" }
```

**Closed semantics of the transaction types:**

| Type | Semantics | Source/Destination rule |
| --- | --- | --- |
| `INCOME` | Income: money enters the wallet from an external source (e.g., salary) | `destination_account_id` required (Internal Wallet); source can be a counterparty or free text |
| `EXPENSE` | Expense: money leaves the wallet to an external destination (e.g., purchase) | `source_account_id` required (Internal Wallet); destination can be a counterparty or free text |
| `TRANSFER` | Movement between two Internal Wallets: debits the source and credits the destination. **Does not change the total net worth** (net zero) | `source_account_id` and `destination_account_id` required, both Internal Wallets and distinct |

**Completeness rule (a side is never empty):** for every type, each side (Source and Destination) must be filled — with an Internal Wallet, a saved Counterparty or Free Text, never nothing:

- `INCOME`: the *Source* must be filled (internal wallet, counterparty or free text — the external origin). Violation → HTTP 400 `{ "error": "For INCOME transactions, the Source is required (wallet, counterparty or free text).", "field": "sourceCustom", "code": "SOURCE_REQUIRED" }`.
- `EXPENSE`: the *Destination* must be filled (counterparty or free text — the external target). Violation → HTTP 400 `{ "error": "For EXPENSE transactions, the Destination is required (counterparty or free text).", "field": "destinationCustom", "code": "DESTINATION_REQUIRED" }`.
- `TRANSFER`: both sides are Internal Wallets (rule above); free text/counterparty does not apply.

**Transfer between different currencies** (e.g., USD → BRL): allowed in the MVP.

- The `value` field is always expressed in the currency of the **source** account.
- Conversion: `base_value = value × rate(source_currency)`; `destination_value = base_value ÷ rate(destination_currency)`, where `rate(m)` is the `exchange_rate_to_base` of currency `m` (see Domain 4.4).
- If any involved currency has no defined rate, the creation of the transfer is **refused with HTTP 400** — unlike the 1:1 fallback used in the forecast (Domain 4.5), here there is real balance movement and the fallback would corrupt the accounts' balances.

**Filling rule (Counterparty vs Free Text):**

- If the user selects a **saved Counterparty** (FR02), the system **populates both** fields: the `counterparty_id` (FK) **AND** the corresponding free-text field (`source_custom` or `destination_custom`) with the counterparty's name. This guarantees that "free text" search always finds the transaction, even if the counterparty is deleted in the future.
- If the user types free text without associating it with a saved counterparty, the `counterparty_id` FK stays null, and only the text field is filled.

#### 4.2. Balance and Integrity — Per-Account Invariant (KPI 03)

For **each account**, the balance must be deterministically derivable from:

`balance(account) = initial_balance(account) + Σ (movements that impact that account)`

Where each **confirmed** transaction contributes exactly once **per affected account**:

- `INCOME`: `+value` to the destination account;
- `EXPENSE`: `−value` to the source account;
- `TRANSFER`: `−value` to the source account and `+converted_value` to the destination account (when the currencies differ, the conversion from Domain 4.1 applies).

**Why not sum all transactions globally:** a transfer (−100 in account A, +100 in account B) does not change the total net worth; the global sum of transactions would generate double counting. The balance is therefore a **per-account** invariant (initial balance + movements that impact that account), never a global sum of transactions. **Future** or **unconfirmed** transactions do not enter the calculation.

The implementation of the `balance` cache follows the rules of **Domain 4.3**.

#### 4.3. Balance Cache (`balance`) — Recalculation Rules

**What it is:** `ACCOUNT.balance` is a **persisted cache**, managed **exclusively by the service layer**. It is never edited directly by the user; it is always derived by the formula from Domain 4.2.

**Rules:**

1. **Calculation scope**: the balance considers only **confirmed** transactions with `date <= today`. **Future transactions** (confirmed or not) and **unconfirmed transactions** (even with a past date) **do not** affect the balance. Confirmed transactions with a future date enter the balance only when the date arrives (via recalculation) and appear in the forecast on the corresponding day (Domain 4.5).
2. **A transfer is an entity with two sides**: a `TRANSFER` is a single record with two sides (source and destination). When persisting, the two impacts are applied **atomically**: `−value` to the source and `+converted_value` to the destination (same value when the currencies are the same).
3. **When to recalculate** — recalculation is triggered **after** each write operation (create/update/delete) that affects balance:
   - **Create transaction**: recalculates the affected account(s) — 1 for `INCOME`/`EXPENSE`, 2 for `TRANSFER`.
   - **Edit transaction**: recalculates the **union** of the accounts affected by the **previous** version and the **new** version. Examples: changing the account of a transaction (A → B) recalculates A and B; changing `EXPENSE` to `TRANSFER` recalculates the old account and the two new ones; changing the date from past to future recalculates the affected account(s) (the transaction leaves the balance); changing the value recalculates the affected account(s).
   - **Delete transaction**: recalculates the affected account(s) — 2 in the case of `TRANSFER`.
   - **Confirm/unconfirm** a template instance (Domain 4.7): equivalent to creating/deleting a transaction (rules above).
   - **Edit `initial_balance`** of an account: recalculates the account itself.
4. **From-zero calculation (not incremental)**: the recalculation redoes the sum **from zero** for each account: `balance = initial_balance + Σ impacts of confirmed transactions with date <= today`. It is not an incremental delta — it avoids the drift of accumulated errors.
5. **Atomicity**: the create/update/delete of the transaction **and** the recalculation of the affected accounts happen in the **same database transaction** (joint commit/rollback). An intermediate state with half of the transfer applied is never observed.
6. **Single-user**: in the MVP the recalculation is synchronous and blocking within the request; there is no race between users.
7. **Audit**: an audit endpoint (see API Contract, section 6) recalculates **all** accounts from zero (manual correction) and compares with the formula from Domain 4.2.

#### 4.4. Currencies and Base Currency — Persistent Domain Configuration

**Entities:**

- `CURRENCY`: currency catalog. Attributes: `code` (ISO 4217, unique), `exchange_rate_to_base` (Decimal, rate relative to the **current base currency**; may be null until the user defines it).
- `APP_SETTINGS`: singleton application configuration, with `base_currency` (e.g., BRL). **The base currency is a persistent domain configuration** — not an ephemeral front-end state.

**Rules:**

1. The exchange rate belongs to the **currency** (`CURRENCY.exchange_rate_to_base`), never to the account. The account only references its currency (`currency_id`).
2. The base currency (`APP_SETTINGS.base_currency`) can be changed by the user at any time. When switching the base from `B` to `B'`:
   - The rate of `B'` must be defined (`CURRENCY.exchange_rate_to_base` of `B'` not null); otherwise the switch is **refused (HTTP 400)** with a clear message (e.g., "Define the rate of currency B' before making it the base currency").
   - All rates are **recalculated**: `new_rate(m) = rate(m) ÷ rate(B')` for every currency `m`; in particular `new_rate(B') = 1`.
3. `CURRENCY.exchange_rate_to_base` is always interpreted **relative to the current base currency** of `APP_SETTINGS`. After a base switch (rule 2), the persisted values are the recalculated ones, so the field name remains semantically correct.
4. Currency without a defined rate (**except the base currency, whose rate is always 1 — rule 6**): **yellow alert** in the forecast (1:1 fallback, Domain 4.5) and **blocking (HTTP 400)** of transfers involving that currency (Domain 4.1).
5. New currency on first use: the `CURRENCY` row is created implicitly (e.g., first account in USD) with a null rate.
6. **The base currency's rate is always 1** — defined automatically, never null (ADR-015). The `CURRENCY` row for the current base is created implicitly on first access with `exchange_rate_to_base = 1`, so `GET /api/currencies` always includes the base with rate 1. Setting a rate for the base currency via `PUT /api/currencies/{baseCode}` is **refused (HTTP 400)** with code `BASE_RATE_FIXED` ("The base currency rate is always 1.").
7. **Rates are deletable** (ADR-015): `DELETE /api/currencies/{code}/rate` clears the rate of a non-base currency (sets it back to null → yellow alert + transfer refusal return). The base currency's rate is **never deletable** (HTTP 400, `BASE_RATE_FIXED`).

#### 4.5. Forecast — Invariants and Calculation Rules (FR07)

**Projection period:**

- The forecast period is the **closed** interval `[start_date, end_date]` — **both dates inclusive**. All transactions with `date` within the interval, **including the end date**, are considered in the calculation.
- Default `start_date`: the current day (today). Default `end_date`: today + X days (X configurable by the user, e.g., 365).

**Initial balance (start-date aware, ADR-014):**

- `forecast_initial_balance(account) = balance(account, start_date − 1)` — the account's balance **as of the day before the window**: `initial_balance(account) + Σ impacts of confirmed transactions with date <= start_date − 1` (the Domain 4.2/4.3 formula). For `start_date = today` this equals the current balance cache.
- Confirmed transactions whose date is inside `[start_date, end_date]` — **including past dates when the window starts before today** — enter the projection on the day corresponding to their date; they are never baked into the initial balance of a window that covers them.

**Day-by-day calculation (deterministic recursion):**

- `balance(account, start_date − 1) = forecast_initial_balance(account)`
- For each day `d` from `start_date` to `end_date` (inclusive): `balance(account, d) = balance(account, d − 1) + day_impact(account, d)`
- `day_impact(account, d)` = sum of the impacts of **all** transactions with `date = d` that affect the account:
  - `INCOME` → `+value` to the destination account;
  - `EXPENSE` → `−value` to the source account;
  - `TRANSFER` → `−value` to the source and `+converted_value` to the destination (conversion from Domain 4.1);
  - sources: (a) **confirmed** one-off transactions with `date = d`; (b) **in-memory** instances of recurring templates (Domain 4.6) whose occurrence date is `d` (respecting the template's `start_date`, `end_date` and `interval`);
  - **unconfirmed** transactions do not enter the calculation (except in simulation).
- **The day's balance is the account's balance AFTER all transactions of the day** (end-of-day state). The intraday order of transactions does not change the result.

**Consolidation in base currency:**

- `total_balance(d) = Σ_account ( balance(account, d) × rate(currency(account)) )`, where `rate(m)` = `CURRENCY.exchange_rate_to_base` of the account's currency (Domain 4.4).
- If any involved currency has no defined rate (`CURRENCY.exchange_rate_to_base` null): **yellow alert** ("Currency XYZ without a defined conversion rate") and 1:1 fallback only for that currency, with a warning that the calculation is incorrect.

**Per-account series (ADR-014):** the forecast response ALSO exposes one series per **active** account — `balance(account, d)` for every day `d` in `[start_date, end_date]` — so the dashboard can draw one line per wallet (colored with `ACCOUNT.color`) plus the combined `total_balance(d)` line. The existing `points[].totalBalance` field is kept for backward compatibility; the series is aligned to the same dates as `points`.

**Forecast invariants:**

1. Reading the forecast is **idempotent and side-effect-free** — the projection **never persists data** (Domain 4.6).
2. Transfers (`TRANSFER`) do not change `total_balance(d)` (net zero), but they do change the individual account balances on the day.
3. For `d = today`, `total_balance(d)` must match the real consolidated balance (KPI 02, error margin < 2%).
4. The end date of the period is **inclusive**: transactions with `date = end_date` are accounted for.
5. The **confirm/skip** simulation of pending instances changes only the displayed result, never the persisted state.

#### 4.6. Recurrence — Model and Calendar Rules (FR05)

**Model derived from the transaction:** the template uses the **same Source/Destination structure as a one-off transaction** (Domain 4.1): `source_account_id`, `destination_account_id`, `source_custom`, `destination_custom` and `counterparty_id`, with the **same per-type validations** (INCOME requires internal `destination_account_id`; EXPENSE requires internal `source_account_id`; TRANSFER requires both, distinct). A generated instance — in the projection or in the confirmation — **inherits all these fields from the template**. The template is not a conceptually different structure from the transaction, but rather a "mold" of it.

**Template attributes:** `value`, `type` (`INCOME`/`EXPENSE`/`TRANSFER`), `category`, `currency`, `start date`, `end date` (optional), `interval` (Daily, Weekly, Monthly, Yearly), `autoConfirm` (**defaults to `true`** — automatic confirmation is the implied behavior, ADR-013; the UI offers no checkbox and no manual confirm action, only SKIP), the optional `occurrenceCount` (quantity of occurrences, e.g. "12 months" = `MONTHLY` + count 12; ADR-013/FR05.4), and the optional field `lastDayOfMonth` (monthly recurrence always on the last day of the month).

**Behavior (Projection):**

- These transactions **DO NOT** generate history records automatically (projection layer).
- When calculating the forecast (Domain 4.5), the system generates future instances **in memory** and displays them with a `willBeAutoConfirmed` flag (based on the template's `autoConfirm` field).
- Automatic confirmation (`autoConfirm`) follows the rules of **Domain 4.7**.
- If `false` (or as a way to anticipate), the user confirms manually through the interface or via the on-demand endpoint (see API Contract, section 6).
- **The projection NEVER persists data**, guaranteeing that the read endpoint is idempotent and side-effect-free. Deletion of recurrences (scope: specific occurrence, this and future ones, or the whole series): see **Domain 4.9**.

**Occurrence generation:**

1. Occurrences are generated from `start_date`, advancing by the `interval` (`DAILY`, `WEEKLY`, `MONTHLY`, `YEARLY`).
2. **Preference for quantity**: the user defines the recurrence by **amount of time** (`occurrenceCount`, e.g. "12 months", "52 weeks") instead of an exact end date. The creation flow always asks for the start date first, then the duration: **X days/weeks/months/years OR an exact end date OR infinite** (no end date, no count). The `end_date` field is optional; `occurrenceCount` is optional.
3. **Exclusive `end_date`**: if the user defines an exact end date and it falls **in the middle of an interval**, the last generated occurrence is the one **before** `end_date` — occurrences on or after `end_date` are not generated. **If a quantity (`occurrenceCount`) is also defined, the limit that comes first applies** — occurrences stop at whichever of (a) the count or (b) `end_date − 1` is reached first.
4. **"Last day of month" mode**: the template can enable `lastDayOfMonth` (applicable to `MONTHLY`). In this mode, all occurrences fall on the **last day** of the corresponding month (e.g., 01/31, 02/28, 03/31), regardless of the start day.

**Calendar cases (MONTHLY and YEARLY):**

- **01/31 → February**: target month without day 31 → the occurrence falls on the **last day** of the target month (02/28 or 02/29).
- **02/29 → non-leap year**: the occurrence falls on **02/28** (never advances to 03/01).
- **Start on 30 or 31**: in months with 31 days it keeps day 30/31; in months with 30 days, 31 → day 30; in February, 30/31 → 02/28 or 02/29.
- **YEARLY**: the same clamping rules apply (e.g., an annual recurrence on 02/29 falls on 02/28 in non-leap years).
- **DAILY / WEEKLY**: no calendar clamping (WEEKLY keeps the same weekday as `start_date`).

**Determinism:** all the rules above are deterministic and independent of timezone/locale — two executions with the same data produce exactly the same dates.

#### 4.7. Automatic Confirmation (`autoConfirm`)

**Decision:** in the MVP **there is no continuous scheduled process**. Automatic confirmation is done by **catch-up at startup**. `autoConfirm` **defaults to `true`** (ADR-013): automatic confirmation is the implied behavior — the interface exposes no checkbox and no manual confirm action, only SKIP (and scoped deletion, Domain 4.9.4). The on-demand endpoint `POST /api/recurring-templates/{templateId}/confirm` remains in the API contract (rule 3) for programmatic use.

**Rules:**

1. **Catch-up at startup**: on startup, the system locates templates with `autoConfirm = true` and generates the occurrences with occurrence date `<= today` that have not yet become confirmed transactions, creating the real records (`is_confirmed = true`) and updating the balances (Domain 4.3). The process is **idempotent**: already-confirmed occurrences are not recreated.
2. **Why no continuous scheduling in the MVP**: it would require a process running continuously; with the app closed, the computer off, or the process stopped, confirmations would be lost. The startup catch-up guarantees that no pending confirmation is lost — it just happens on the next run.
3. **On-demand confirmation**: a specific endpoint (see API Contract, section 6) manually confirms a specific occurrence (or all due ones) of a template — also useful for `autoConfirm = true` when the user wants to anticipate.
4. **App left unopened for days**: on the next startup, **all** occurrences due since the last run are confirmed at once (one transaction per occurrence). There is no "window" limit in the MVP.
5. **The projection never persists** (Domain 4.6): reading the forecast confirms nothing — confirmation only happens via startup catch-up or an explicit endpoint.

#### 4.8. Account (`ACCOUNT`) vs Counterparty (`COUNTERPARTY`)

**Definitions:**

- **Account = where the money is.** Wallet, bank account, physical cash, or investment that the user tracks as net worth. It has a balance (cache, Domain 4.2), a currency, and participates in the forecast.
- **Counterparty = with whom/which entity the operation happened.** Person, company, or institution **external** — the other side of a transaction (e.g., "XP Company", "Market", "John"). The counterparty **never** holds money tracked by the application.

**Rules:**

1. If the user tracks money at an institution, it is an **Account** (e.g., "Inter Bank" as a wallet with balance).
2. If the entity is just the other side of an operation, it is a **Counterparty** (e.g., "XP Company" as a salary source or a purchase destination).
3. The user decides the role: if they want to see that entity's balance in net worth/forecast → **Account**; if it is just the other side of operations → **Counterparty**. Transfers between wallets are `TRANSFER` between accounts — they never use counterparties.
4. `COUNTERPARTY` **has no** `INTERNAL/EXTERNAL` **type**: every counterparty is, by definition, external. Internal entities are represented exclusively by `ACCOUNT`.

#### 4.9. Deletion Rules

**General philosophy:** every deletion of an entity with relationships requires an **explicit user decision** between **logical deletion** (the entity disappears from the interface, but the related data is preserved) and **physical deletion** (the entity and the related data are truly removed, with recalculation of balances — Domain 4.3). The interface always informs the number of affected records before confirming.

**Per entity:**

1. **Category**: direct **physical** deletion, without an additional dialog. Transactions that reference it are reassigned to the default **"Other"** category (created automatically on first use; never deletable). **Recurring templates that reference it are also reassigned to "Other"** — future occurrences continue to be generated, just with the default category. No transaction is deleted.
2. **Account**:
   - Without transactions: direct physical deletion.
   - With history: the user chooses between:
     - **Logical**: the account becomes **inactive** — it disappears from lists and charts, keeps transactions and balance persisted, stays **out of the total balance and the forecast**; it can be reactivated or included via an explicit filter ("include inactive").
     - **Physical**: deletes the account **and all transactions** in which it is the source or destination, recalculating the balances of **all** other affected accounts (Domain 4.3).
3. **Counterparty**:
   - Never used: direct physical deletion.
   - Previously used: the user chooses between:
     - **Logical**: the counterparty becomes **inactive** (disappears from the interface). The transactions **and the recurring templates** remain intact — free-text search keeps finding them because `source_custom`/`destination_custom` were filled at creation (Domain 4.1); the `counterparty_id` FK keeps pointing to the inactive counterparty, so counterparty search keeps working (including in templates).
     - **Physical**: deletes the counterparty **and all transactions** that reference it, recalculating the balances (Domain 4.3). **Recurring templates that reference it have the `counterparty_id` FK nulled** (the `_custom` free text remains, so future occurrences keep being generated, just without a linked counterparty).
4. **Recurrence (template)** — the deletion of occurrences is always physical; the user chooses the scope:
   - **Only this occurrence**: the occurrence of the selected date is deleted — if already confirmed, the transaction is deleted (balance recalculation); if not yet confirmed, it is discarded. In both cases, the date is recorded in `SKIPPED_OCCURRENCE` so the occurrence is **never** regenerated or confirmed (not even by the Domain 4.7 catch-up).
   - **This and future ones**: the current occurrence and all subsequent ones are deleted (confirmed transactions deleted with recalculation; projections discarded) and the series is **terminated**: the template receives `end_date` = the day before the date of the deleted occurrence.
   - **All in the series**: physically deletes the template **and all** confirmed transactions generated by it (balance recalculation); no future occurrence is generated.
5. **Consistency**: the same decision (logical vs physical; series scope) is offered at **all** deletion points in the system — there is never silent deletion of transactions.

### 5. Data Modeling (Main Entities)

```mermaid
erDiagram
    ACCOUNT ||--o{ TRANSACTION : "source/target"
    ACCOUNT {
        uuid id PK
        string name
        decimal balance "CACHE (computed via service)"
        decimal initial_balance "Initial balance provided by the user"
        uuid currency_id FK "Account currency (CURRENCY)"
        string color
        datetime created_at
    }
    CURRENCY {
        uuid id PK
        string code "ISO 4217 code (e.g., BRL, USD, EUR) - unique"
        decimal exchange_rate_to_base "Rate relative to the current base currency (may be null)"
        datetime updated_at
    }
    APP_SETTINGS {
        uuid id PK
        string base_currency "Base currency for consolidation (e.g., BRL)"
        datetime updated_at
    }
    ACCOUNT }o--|| CURRENCY : "currency"
    CATEGORY ||--o{ TRANSACTION : "categorizes"
    CATEGORY {
        uuid id PK
        string name
        string color
    }
    COUNTERPARTY ||--o{ TRANSACTION : "appears_in"
    COUNTERPARTY {
        uuid id PK
        string name "With whom/which entity the operation happened (external entity)"
    }
    RECURRING_TEMPLATE {
        uuid id PK
        decimal value
        enum type "INCOME, EXPENSE, TRANSFER"
        date start_date
        date end_date
        int occurrence_count "Optional quantity of occurrences (e.g., 12 = 12 months); limit that comes first with end_date (ADR-013)"
        enum interval "DAILY, WEEKLY, MONTHLY, YEARLY"
        boolean auto_confirm "Defaults to true (implied automatic confirmation, ADR-013)"
        boolean last_day_of_month "If true and interval=MONTHLY, always occurs on the last day of the month"
        string currency
        string source_custom "Free text (always populated, even with a saved counterparty)"
        string destination_custom "Free text (always populated, even with a saved counterparty)"
        uuid source_account_id FK "May be null"
        uuid destination_account_id FK "May be null"
        uuid category_id FK
        uuid counterparty_id FK
    }
    ACCOUNT ||--o{ RECURRING_TEMPLATE : "source/target"
    CATEGORY ||--o{ RECURRING_TEMPLATE : "categorizes"
    COUNTERPARTY ||--o{ RECURRING_TEMPLATE : "appears_in"
    RECURRING_TEMPLATE ||--o{ SKIPPED_OCCURRENCE : "skips"
    SKIPPED_OCCURRENCE {
        uuid id PK
        uuid template_id FK
        date occurrence_date "Skipped/deleted occurrence - never regenerated nor confirmed"
    }
    TRANSACTION {
        uuid id PK
        decimal value
        enum type "INCOME, EXPENSE, TRANSFER"
        date date
        string description "Optional free text (ADR-012)"
        string currency
        string source_custom "Free text (always populated, even with a saved counterparty)"
        string destination_custom "Free text (always populated, even with a saved counterparty)"
        uuid source_account_id FK "May be null"
        uuid destination_account_id FK "May be null"
        uuid category_id FK
        uuid counterparty_id FK "Optional, link to a saved counterparty"
        boolean is_confirmed
        datetime created_at
    }
```

### 6. REST API Contract

**General conventions:**

- Base URL: `/api`. Format: JSON (`application/json`), UTF-8.
- IDs: UUID. Dates: ISO-8601 (`yyyy-MM-dd`). Date-times: ISO-8601 with timezone (`yyyy-MM-dd'T'HH:mm:ssXXX`).
- Monetary values (`value`, `balance`, `initial_balance`, `exchange_rate_to_base`): serialized as **decimal string** (e.g., `"150.75"`) to avoid floating-point precision loss.
- **Errors**: consistent JSON envelope, always with `code` (machine-readable) and, when applicable, `field`:
  ```json
  { "error": "For EXPENSE transactions, the Source must be an internal account.", "field": "sourceAccountId", "code": "INVALID_SOURCE_ACCOUNT" }
  ```
  - `400` — validation/business rule violated; `404` — nonexistent resource; `409` — uniqueness violation (e.g., duplicate name).
- **Pagination**: query params `page` (1-based, default 1), `size` (default 20, max 100), `sort` (e.g., `date,desc`). Response in envelope:
  ```json
  { "items": [ ... ], "page": 1, "size": 20, "totalItems": 345, "totalPages": 18 }
  ```
- **Default transaction ordering**: `date desc, createdAt desc`.
- **Transaction filters (FR06)**: `dateFrom`, `dateTo`, `categoryId`, `accountId`, `counterpartyId` and `q` (free text — searches `source_custom`, `destination_custom` and the counterparty name).
- **Idempotency**: writes (POST) accept the `Idempotency-Key` header (UUID) — resending the same key returns the already-created resource (200) without duplicating. Reading the forecast and the Domain 4.7 catch-up are idempotent by construction.

**Endpoints:**

| Method | URL | Description | Responses |
| --- | --- | --- | --- |
| POST | `/api/accounts` | Create account (FR01) | 201, 400, 409 |
| GET | `/api/accounts` | List active accounts (`?includeInactive=true` to include inactive ones, Domain 4.9) | 200 |
| GET | `/api/accounts/{id}` | Get account | 200, 404 |
| PUT | `/api/accounts/{id}` | Update account (changing `initial_balance` triggers recalculation, Domain 4.3) | 200, 400, 404, 409 |
| DELETE | `/api/accounts/{id}?mode=logical\|physical` | Delete account with history requires `mode` (Domain 4.9) | 204, 400, 404 |
| POST | `/api/categories` | Create category (FR04) | 201, 400, 409 |
| GET | `/api/categories` | List categories | 200 |
| PUT / DELETE | `/api/categories/{id}` | Update / delete (deletion reassigns to "Other", Domain 4.9) | 200/204, 400, 404, 409 |
| POST | `/api/counterparties` | Create counterparty (FR02) | 201, 400, 409 |
| GET | `/api/counterparties` | List (`?includeInactive=true` for inactive ones) | 200 |
| PUT / DELETE | `/api/counterparties/{id}?mode=logical\|physical` | Update / delete (Domain 4.9) | 200/204, 400, 404, 409 |
| POST | `/api/transactions` | Create transaction (per-type validations, Domain 4.1) | 201, 400, 404 |
| GET | `/api/transactions` | List with pagination and filters (FR06) | 200 |
| PUT | `/api/transactions/{id}` | Update (recalculation of the union of accounts, Domain 4.3) | 200, 400, 404 |
| DELETE | `/api/transactions/{id}` | Delete (balance recalculation, Domain 4.3) | 204, 404 |
| POST | `/api/recurring-templates` | Create template (FR05) | 201, 400, 404 |
| GET | `/api/recurring-templates` | List templates | 200 |
| PUT | `/api/recurring-templates/{id}` | Update template | 200, 400, 404 |
| DELETE | `/api/recurring-templates/{id}?scope=occurrence\|series-from\|all&date=yyyy-MM-dd` | Delete with scope (Domain 4.9) | 204, 400, 404 |
| POST | `/api/recurring-templates/{templateId}/confirm` | Confirm on demand (Domain 4.7); optional body `{ "occurrenceDate": "yyyy-MM-dd" }` | 200, 400, 404 |
| GET | `/api/forecast?startDate&endDate` | Forecast (Domain 4.5) — **idempotent, never persists** | 200, 400 |
| GET | `/api/currencies` | List currencies (the base currency always appears with rate 1, ADR-015) | 200 |
| PUT | `/api/currencies/{code}` | Set the currency's `exchange_rate_to_base` (refused with 400 `BASE_RATE_FIXED` for the base currency, whose rate is always 1 — Domain 4.4/ADR-015) | 200, 400, 404 |
| DELETE | `/api/currencies/{code}/rate` | Delete a non-base currency's `exchange_rate_to_base` (back to null → alert/transfer refusal return; the base rate is never deletable — 400 `BASE_RATE_FIXED`, ADR-015) | 204, 400, 404 |
| GET / PUT | `/api/settings` | Get/update `APP_SETTINGS.base_currency` (switching recalculates rates, Domain 4.4) | 200, 400 |
| GET | `/api/accounts/recalc` | Audit: recalculate all balances from zero (Domain 4.2/4.3) | 200 |

**Examples:**

1. `POST /api/transactions` — cross-currency transfer (Domain 4.1):
   ```json
   {
     "type": "TRANSFER",
     "value": "100.00",
     "currency": "USD",
     "date": "2025-09-01",
     "sourceAccountId": "11111111-1111-1111-1111-111111111111",
     "destinationAccountId": "22222222-2222-2222-2222-222222222222",
     "categoryId": null,
     "counterpartyId": null,
     "sourceCustom": null,
     "destinationCustom": null
   }
   ```
   → `201` (different currencies: the back-end calculates and returns `destinationValue`):
   ```json
   {
     "id": "33333333-3333-3333-3333-333333333333",
     "type": "TRANSFER",
     "value": "100.00",
     "currency": "USD",
     "destinationValue": "520.00",
     "destinationCurrency": "BRL",
     "date": "2025-09-01",
     "sourceAccountId": "11111111-1111-1111-1111-111111111111",
     "destinationAccountId": "22222222-2222-2222-2222-222222222222",
     "isConfirmed": true,
     "createdAt": "2025-08-24T10:00:00Z"
   }
   ```
2. `GET /api/transactions?page=2&size=20&dateFrom=2025-01-01&dateTo=2025-12-31&accountId=22222222-2222-2222-2222-222222222222&q=market&sort=date,desc` → `200`:
   ```json
   {
     "items": [ { "id": "...", "type": "EXPENSE", "value": "45.90", "date": "2025-03-10", "sourceCustom": "Central Market" } ],
     "page": 2, "size": 20, "totalItems": 345, "totalPages": 18
   }
   ```
3. `GET /api/forecast?startDate=2025-08-24&endDate=2026-08-24` → `200`:
   ```json
   {
     "baseCurrency": "BRL",
     "startDate": "2025-08-24",
     "endDate": "2026-08-24",
     "points": [ { "date": "2025-08-24", "totalBalance": "12500.00" }, { "date": "2025-08-25", "totalBalance": "12454.10" } ],
     "series": [
       { "accountId": "11111111-1111-1111-1111-111111111111", "name": "Inter Bank", "color": "#00FF00", "currency": "BRL",
         "points": [ { "date": "2025-08-24", "balance": "10000.00" }, { "date": "2025-08-25", "balance": "9954.10" } ] }
     ],
     "warnings": [ { "code": "MISSING_EXCHANGE_RATE", "currency": "EUR" } ]
   }
   ```
4. Errors:
   ```json
   { "error": "Account not found.", "code": "ACCOUNT_NOT_FOUND" }
   { "error": "Account name already exists.", "code": "DUPLICATE_NAME", "field": "name" }
   ```

### 7. Key Performance Indicators (Product KPIs)

| ID | KPI | Metric/Target | Validation Method |
| --- | --- | --- | --- |
| **KPI 01** | **Forecast Performance** | Compute the projection for 5 years (1,825 days) with 300 recurring transactions in **< 300ms**. | Unit performance test in the back-end. |
| **KPI 02** | **Forecast Accuracy** | Balance projected for the current day vs. the real consolidated balance at the end of the day. Error margin **< 2%**. (Manual/visual validation, since it depends on entries made by the user on the day). | **Internal** audit endpoint (not exposed in the MVP public API — section 6) that computes the daily percentage difference (used in manual tests or continuous integration). |
| **KPI 03** | **Balance Integrity** | For **each account**, the balance must be deterministically derivable from: `balance(account) = initial_balance(account) + Σ (movements that impact that account)`. Where each **confirmed** transaction contributes exactly once **per affected account**: `INCOME` → `+value` to the destination; `EXPENSE` → `−value` to the source; `TRANSFER` → `−value` to the source and `+converted_value` to the destination (when currencies differ, conversion from Domain 4.1). **Why not sum globally**: a transfer does not change the total net worth — a global sum would cause double counting; the balance is a **per-account** invariant. **Future** or **unconfirmed** transactions do not enter the calculation. | The `balance` field is a **cache managed exclusively by the service layer**. After each create/update/delete, the recalculation redoes the sum **from zero** for **all affected accounts** (two in the case of `TRANSFER`). Audit endpoint (`/api/accounts/recalc`) available for manual corrections. Automated test: for each account, compare the persisted `balance` with the value derived from the formula (zero divergence). Detailed cache rules: see **Domain 4.3**. |

> KPI 04 (development agility — back-end startup in < 8s) is an **Implementation** metric and is in Part III, section 9.

---

# PART III — TECHNICAL CONSTRAINTS & ARCHITECTURE DECISION RECORD (ADR)

> This part gathers the technology decisions as **constraints** and **ADRs**. No business rule depends on it: changing any item here does not alter the Functional Specification (Parts I and II).

### 8. Technology Constraints (Technical Constraints)

#### 8.1. Back-end Stack

| Layer | Technology | Justification |
| --- | --- | --- |
| **Language** | **Java 25 (LTS)** | Most recent LTS version with support until 2032. Offers native Virtual Threads (Project Loom), advanced pattern matching and excellent performance. |
| **Framework** | **Spring Boot 4.1.x** | Based on Spring Framework 7.0. Compatible with Jakarta EE 11, "first-class" support for Java 25 and Virtual Threads, and mature native DI. |
| **ORM / Persistence** | **Spring Data JPA** + **Hibernate 7.x** + **Flyway** | Robust abstraction. We will use `hibernate-community-dialects` for the SQLite dialect in the local profile, and `PostgreSQLDialect` in the production profile. |
| **Validation** | **Jakarta Validation 3.1** (with Hibernate Validator) | Jakarta EE 11 standard, integrated into Spring Boot 4.1. |
| **API Documentation** | **Springdoc OpenAPI 3.1.x** | Automatic Swagger/OpenAPI 3.1 generation for the endpoints (ex-NFR04; accessible at `/swagger-ui.html`). The 2.6.x line targets Spring Boot 3.x and cannot run on Spring Boot 4.x — see ADR-008. |
| **Build Management** | **Gradle (Kotlin DSL)** | Clear and flexible management, with typed build scripts and better caching. |
| **Dependency Injection** | Spring IoC (constructor injection) | Native and robust. |
| **JDBC Drivers** | SQLite: `org.xerial:sqlite-jdbc` (compatible with Java 25)  <br>PostgreSQL: `org.postgresql:postgresql` | Enable local/server portability (NFR02). |

#### 8.2. Front-end Stack (Web First)

- **Framework**: React + TypeScript (Vite).
- **Styling**: Tailwind CSS.
- **Charts**: Recharts.
- **Dependency Injection**: Context API + Zustand. Variable `VITE_BACKEND_MODE=local|remote` (defines the API URL and token behavior; the front-end **always** uses the API — see 8.5).
- **Persistence**: there is no database in the browser — the data lives in the back-end (local SQLite / remote PostgreSQL, see 8.5).

**HTTP client implementation (conditional JWT interceptor):**

```typescript
// api/client.ts
export const apiClient = axios.create({ baseURL: import.meta.env.VITE_API_URL });

// Conditional JWT interceptor
apiClient.interceptors.request.use((config) => {
  const mode = import.meta.env.VITE_BACKEND_MODE;
  if (mode === 'remote') {
    const token = localStorage.getItem('authToken');
    if (token) config.headers.Authorization = `Bearer ${token}`;
  }
  // In 'local' mode, no token is attached
  return config;
});
```

#### 8.3. Environment Profiles

- `application-local.properties`: SQLite (`jdbc:sqlite:dineiro.db`), Hibernate DDL `update` or with Flyway, detailed logging.
- `application-prod.properties`: PostgreSQL (via environment variables), with an optimized connection pool (HikariCP).

#### 8.4. Project Structure (Gradle)

```
dineiro-backend/
├── build.gradle.kts
├── settings.gradle.kts
├── src/
│   ├── main/
│   │   ├── java/
│   │   │   └── com/dineiro/
│   │   │       ├── DineiroApplication.java
│   │   │       ├── config/
│   │   │       ├── controller/
│   │   │       ├── service/
│   │   │       ├── repository/
│   │   │       └── entity/
│   │   └── resources/
│   │       ├── application.properties
│   │       ├── application-local.properties
│   │       ├── application-prod.properties
│   │       └── db/migration/
│   └── test/
│       └── java/
```

#### 8.5. Implementation Requirements (ex-FR09, ex-FR08 and Local Architecture)

**Single Source of Truth (Local Architecture):** in normal MVP use (single-user, user's machine), the **source of truth is the SQLite database**, accessed via the Spring Boot API. The front-end **always talks to the API** — including locally. There is no persistence layer in the browser (IndexedDB/Dexie was removed from the architecture).

Consequences:

1. `VITE_BACKEND_MODE=local`: the front-end points to the Spring Boot API running on the machine (e.g., `http://localhost:8080`), which uses SQLite (`jdbc:sqlite:dineiro.db`). No token is attached.
2. `VITE_BACKEND_MODE=remote`: the front-end points to the server (PostgreSQL) and attaches a JWT.
3. In both modes the API contract is the same: `ITransactionService` → `RemoteTransactionService` (Axios). There is no duplicated business logic in the front-end.
4. The user does not lose data when closing the tab: the entries are in SQLite (back-end persistence, NFR05).
5. The "two backends" problem is eliminated: there is no divergence between IndexedDB and SQLite — there is **a single place** where the data lives.

**Front-end Dependency Injection (ex-FR09):** the Web front-end uses services with an interface (`ITransactionService`) and a **single implementation** (`RemoteTransactionService` with Axios), without IndexedDB — details and code in section **8.6**.

**Authentication (ex-FR08):**

- In `remote` mode, `RemoteTransactionService` instantiates `axios` with an **interceptor** that attaches a JWT token (stored in `localStorage` under the `authToken` key) to the `Authorization: Bearer <token>` header.
- In `local` mode (front-end pointing to the local Spring Boot API), the interceptor **does not attach any header** (or attaches a dummy token only for structural purposes, with no validity). The front-end has no login screen; in `local` mode it simply sends no token.
- The backend will have a `OncePerRequestFilter` that, if it detects the property `app.security.enabled=false` (in the `local` profile), skips JWT validation and allows all routes. In the `prod` profile, the filter requires a valid token.

#### 8.6. Communication Architecture (Dependency Injection)

```typescript
// Interface
interface ITransactionService {
  create(data: TransactionDTO): Promise<Transaction>;
  list(filters: FilterDTO): Promise<Transaction[]>;
}

// Single Implementation (Spring Boot API) — used in local AND remote mode
class RemoteTransactionService implements ITransactionService {
  constructor(private http: AxiosInstance) {}
  async create(data) { return this.http.post('/api/transactions', data); }
}

// Factory (defined by the .env): VITE_BACKEND_MODE = 'local' | 'remote'
// In BOTH modes the front-end talks to the API; the difference is the base URL
// and whether the JWT token is attached or not. There is NO IndexedDB implementation.
const apiBaseUrl = import.meta.env.VITE_BACKEND_MODE === 'local'
  ? 'http://localhost:8080'           // Spring Boot + SQLite on the machine
  : import.meta.env.VITE_API_URL;     // server (PostgreSQL + JWT)

const transactionService = new RemoteTransactionService(axios.create({ baseURL: apiBaseUrl }));
```

### 9. Development KPIs

| ID | KPI | Metric/Target | Validation Method |
| --- | --- | --- | --- |
| **KPI 04** | **Development Agility** | Back-end (Spring Boot + Gradle) must start in local mode (SQLite) in **< 8 seconds**. | Manual monitoring during development (`./gradlew bootRun`). |

### 10. Architecture Decision Records (ADR)

> Format: **Context** → **Decision** → **Consequences**. Each ADR records a decision that shaped the domain or the implementation; new decisions should be added here instead of silently changing the specification.

#### ADR-001 — Single local source of truth (SQLite via API)

- **Context**: the old document defined two "local backends" (SQLite in the back-end and IndexedDB in the front-end), leaving ambiguous who was the source of truth in local single-user use.
- **Decision**: the source of truth is the **SQLite** database, accessed via the Spring Boot API. The front-end **always** talks to the API, including locally; IndexedDB/Dexie was removed from the architecture.
- **Consequences**: no divergence between databases; persistence guaranteed in the back-end (NFR05); the front-end does not duplicate business logic; the API contract is the same in `local` and `remote`.

#### ADR-002 — Exchange rate belongs to the currency; base currency is persistent

- **Context**: the rate was an attribute of the account (`exchange_rate_to_base` on `ACCOUNT`) and the base currency was configured in the front-end — switching the base invalidated the meaning of the rates and there was no persistent preference configuration.
- **Decision**: create the `CURRENCY` entity (with `exchange_rate_to_base` relative to the current base) and `APP_SETTINGS` (with `base_currency`). When switching the base, all rates are recalculated (`new_rate(m) = rate(m) ÷ rate(new_base)`), blocking the switch if the new base has no defined rate.
- **Consequences**: the field name remains semantically correct after switches; accounts only reference the currency; a single rate per currency avoids inconsistencies.

#### ADR-003 — Three transaction types with closed semantics

- **Context**: the document used `INCOME`/`EXPENSE` but also defined internal transfers, without deciding whether a transfer was income, expense, or a third type, nor how to handle different currencies.
- **Decision**: close the semantics to `INCOME`, `EXPENSE` and `TRANSFER` (internal and distinct source and destination; net zero). Cross-currency transfers are allowed, with `value` in the source currency and conversion via the currency rates; without a defined rate, the operation is refused (400).
- **Consequences**: deterministic per-type validations; the consolidated balance is not affected by transfers; per-account balance recalculation rules (Domain 4.3).

#### ADR-004 — `RECURRING_TEMPLATE` derived from the transaction model

- **Context**: the template had a single `account_id` and had neither `currency` nor source/destination, diverging from the transaction model.
- **Decision**: the template uses the same source/destination structure as the transaction (`source_account_id`, `destination_account_id`, `source_custom`, `destination_custom`, `counterparty_id`, `currency`) and the same per-type validations — the template is a "mold" of the transaction.
- **Consequences**: generated instances inherit all fields; less duplicated logic; `TRANSFER` recurrences are supported.

#### ADR-005 — `autoConfirm` by startup catch-up (no continuous process)

- **Context**: scheduling confirmations with `@Scheduled` would require a 24/7 running process; with the app closed or the computer off, confirmations would be lost.
- **Decision**: in the MVP there is no continuous scheduling — on startup, the system performs the catch-up of due occurrences (`<= today`) of templates with `autoConfirm = true`, idempotently; on-demand confirmation remains available via endpoint.
- **Consequences**: no pending confirmation is lost (it only delays until the next run); simple and testable behavior; no dependency on scheduling infrastructure.

#### ADR-006 — `COUNTERPARTY` without an `INTERNAL/EXTERNAL` type

- **Context**: `COUNTERPARTY` had `type = INTERNAL/EXTERNAL`, confusing it with `ACCOUNT` (which already represents an internal entity with balance).
- **Decision**: Account = **where the money is**; Counterparty = **with whom/which entity the operation happened** (always external). The `type` field was removed; internal entities are represented exclusively by `ACCOUNT`.
- **Consequences**: unambiguous conceptual model; examples like "Inter Bank" classified as Account; fewer possible invalid states.

#### ADR-007 — `balance` as a from-zero derived cache

- **Context**: the balance was described as a "cache", but the mathematical rule was ambiguous (a global sum would cause double counting with transfers).
- **Decision**: `balance(account) = initial_balance(account) + Σ (movements that impact the account)`, with **from-zero** recalculation (not incremental) after each write, covering **all** affected accounts (union of old/new versions on edit), in the same database transaction (atomicity).
- **Consequences**: verifiable per-account invariant (KPI 03); audit endpoint for manual correction; predictable behavior for transfers and multi-account edits.

#### ADR-008 — Springdoc 3.x for Spring Boot 4.x

- **Context**: section 8.1 pinned `springdoc-openapi` 2.6.x for API documentation. That line is built against Spring Boot 3.x / Spring Framework 6 and cannot run on the pinned stack (Spring Boot 4.1.x, Spring Framework 7, Jakarta EE 11): the pinned version is **unavailable for the pinned stack at build time**. The Springdoc 3.x line is the first to support Spring Boot 4 / Spring Framework 7.
- **Decision**: upgrade the API documentation dependency from springdoc-openapi 2.6.x to **springdoc-openapi 3.1.x (3.1.0)**, keeping the same purpose — automatic Swagger/OpenAPI 3.1 generation for the endpoints (ex-NFR04), accessible at `/swagger-ui.html`.
- **Consequences**: Swagger UI remains at `/swagger-ui.html` and OpenAPI 3.1 generation is preserved; the section 8.1 table and the plan traceability (§3.6) are updated; there is **no functional impact** on Parts I and II (documentation is an implementation concern, per the three-level split).

#### ADR-009 — Logical deletion state (`active`) columns on `ACCOUNT` and `COUNTERPARTY`

- **Context**: the §5 ERD lists `ACCOUNT` and `COUNTERPARTY` without any state column, but Domain 4.9.2 ("the account becomes **inactive**") and 4.9.3 ("the counterparty becomes **inactive**") require logical deletion, S2 requires `?includeInactive=true` listing, and S6 implements the delete modes. The ERD is a summary diagram; the state column is demanded by the domain rules themselves.
- **Decision**: add a boolean `active` column (default `true`) to `ACCOUNT` and `COUNTERPARTY` only. `active=false` hides the entity from default lists/charts/forecast and keeps it out of the total balance; `?includeInactive=true` restores visibility. Categories and recurring templates are never logically deleted (template deletion scopes are physical, Domain 4.9.4), so they need no state column.
- **Consequences**: the schema has two columns beyond the §5 diagram, required by Domain 4.9; no functional contract change; traceability tables updated in the plan.

#### ADR-010 — Persist the destination side of a `TRANSFER` (`destination_value`, `destination_currency`)

- **Context**: the §5 ERD gives `TRANSACTION` a single `value` (always expressed in the source currency, Domain 4.1). But Domain 4.2/4.3 require the per-account balance to be deterministically derivable — a cross-currency transfer credits the destination account with `converted_value` (Domain 4.1). If that converted amount were recomputed at recalculation time from the *current* exchange rates, the balance would drift whenever rates change (base switches, Domain 4.4 rule 2) and KPI 03 (zero divergence) would fail. The §6 response already returns `destinationValue`/`destinationCurrency`, so the information exists at creation time.
- **Decision**: persist `destination_value` (decimal, TEXT in SQLite) and `destination_currency` (ISO code) on `TRANSACTION`, populated for `TRANSFER` records at creation/update: `destination_value = value × rate(source) ÷ rate(destination)`, `destination_currency` = destination account's currency code. For same-currency transfers `destination_value = value`. `INCOME`/`EXPENSE` keep both null (their destination/source side uses `value` directly).
- **Consequences**: the balance recalculation (Domain 4.3) sums the stored destination side — exact and rate-change-independent (KPI 03); two columns beyond the §5 diagram, added by migration V3; no functional contract change (the API already exposed `destinationValue`).

#### ADR-011 — `template_id` link on `TRANSACTION` (generated occurrences)

- **Context**: the §5 ERD has no relationship between `TRANSACTION` and `RECURRING_TEMPLATE`, but Domain 4.7 (startup catch-up) requires idempotency — "already-confirmed occurrences are not recreated" — and Domain 4.9.4 (series deletion) requires "delete the template **and all confirmed transactions generated by it**". Without a link, the system would have to guess which transactions came from a template (heuristic value/date/account matching — fragile and incorrect when the user has identical manual transactions).
- **Decision**: add a nullable `template_id` FK on `TRANSACTION`. Transactions created by the Domain 4.7 catch-up or the on-demand confirm endpoint (Domain 4.7 rule 3) carry it. Idempotency becomes: a generated occurrence is already confirmed iff a confirmed transaction exists with `template_id = tpl` and `date = occurrence`. Series deletion (S6) uses the same link. (SQLite cannot add FK constraints via ALTER TABLE; the column is a plain reference with application-level integrity.)
- **Consequences**: one nullable column beyond the §5 diagram (migration V4); deterministic catch-up idempotency; S6 series deletion becomes a simple query; manual transactions are unaffected (null template_id).

#### ADR-012 — `description` field on `TRANSACTION`

- **Context**: Domain 4.1 and the §5 ERD give `TRANSACTION` no free-form annotation field; the review asked for a description on one-off transactions (FR03.7).
- **Decision**: add an optional `description` (varchar, free text) to `TRANSACTION` only — e.g. "August electricity bill". It is a display/annotation field: it plays no role in balances, filtering beyond the existing `q` free-text search scope, or conversions. `RECURRING_TEMPLATE` does not get the field in the MVP (the template is a "mold"; a description is per-transaction — templates can adopt it later as an additive field without breaking the contract).
- **Consequences**: one nullable column beyond the §5 diagram (migration V6); the API request/response gains an optional additive field (no functional contract change); generated occurrences carry no description.

#### ADR-013 — `autoConfirm` default-on (implied) + skip-only occurrence UX; `occurrenceCount` duration

- **Context**: FR05.5/5.6 — the MVP UI asked the user to tick an `autoConfirm` checkbox and manually confirm occurrences. The review: automatic confirmation should be implied (no checkbox) and the user should only skip occurrences. Domain 4.6 item 2 already prefers quantity-based durations ("12 months", "52 weeks"), but the API/UI had no quantity field.
- **Decision**:
  1. `autoConfirm` **defaults to `true`** when omitted (the field stays in the API for explicitness; explicit `false` remains supported and disables the Domain 4.7 catch-up for that template).
  2. The UI exposes **no checkbox** and **no manual confirm action** — occurrences are confirmed automatically by the startup catch-up; the user's only interactions are SKIP (simulation + persistent skip/deletion, Domain 4.9.4). `POST /api/recurring-templates/{templateId}/confirm` **remains in the API contract** (Domain 4.7 rule 3) for programmatic/on-demand use.
  3. Templates gain an optional `occurrenceCount` (positive integer) expressing the duration as a quantity of intervals (e.g. `MONTHLY` + 12 = "12 months"). The creation flow asks for the start date, then **X days/weeks/months/years OR an exact end date OR infinite**. When both `occurrenceCount` and `endDate` are set, the limit that comes first applies (Domain 4.6 rule 3).
- **Consequences**: templates created without `autoConfirm` are auto-confirmed by the catch-up; one nullable column (`occurrence_count`) beyond the §5 diagram (migration V6); the forecast/confirm/catch-up paths share the same count-aware occurrence generator, so behavior is deterministic.

#### ADR-014 — Forecast per-account series + selectable window + start-date-aware initial balance

- **Context**: FR07.2–7.4 / 4.5.1–4.5.3 — the dashboard could not select start/end dates, drew a single line, and the initial balance was always the current balance cache even when the window started in the past (past transactions were baked into day 1 instead of appearing on their actual dates).
- **Decision**:
  1. The forecast response gains a per-account series: `series: [{ accountId, name, color, currency, points: [{ date, balance }] }]`, one entry per **active** account, aligned to the same dates as `points`. `points[].totalBalance` is **kept** for backward compatibility (the combined line).
  2. `forecast_initial_balance(account) = balance(account, start_date − 1)` — computed from zero with the Domain 4.2/4.3 formula (initial_balance + Σ confirmed impacts with `date <= start_date − 1`), so past windows place transactions on their real dates. For `start_date = today` it equals the current balance cache (KPI 02 at d=today unchanged).
  3. The UI gains start/end date pickers (defaults: today / today + X).
- **Consequences**: additive response extension (backward compatible); the forecast engine computes as-of balances instead of reading the cache directly (a handful of extra aggregate queries — KPI 01 budget preserved); per-wallet lines are colored with `ACCOUNT.color` (FR01).

#### ADR-015 — Base currency rate auto-1; deletable rates (base never deletable)

- **Context**: NFR05.2/5.3, 4.4.1 — the base currency itself needed a manually defined rate (or produced a missing-rate alert with 1:1 fallback), and there was no way to delete a conversion rate once set.
- **Decision**:
  1. The current base currency's `exchange_rate_to_base` is **always `1`, defined automatically, never null**. The `CURRENCY` row for the base is created implicitly on first access with rate 1, so `GET /api/currencies` always includes the base with 1. Setting a rate for the base via `PUT /api/currencies/{baseCode}` is **refused (400 `BASE_RATE_FIXED`)**.
  2. Rates of non-base currencies are deletable via the new endpoint **`DELETE /api/currencies/{code}/rate`** (sets the rate back to null → yellow alert + transfer refusal return). The base rate is **never deletable** (400 `BASE_RATE_FIXED`).
  3. Domain 4.4 rules 4/6/7 and the §6 endpoint table are updated accordingly.
- **Consequences**: one new endpoint; the base currency can never produce a missing-rate alert; after a base switch the new base is already 1 by rule 2 (`rate(B') ÷ rate(B')`); the settings UI shows the base rate as fixed 1.
