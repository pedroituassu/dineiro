# Dineiro — Implementation Plan (Spec-Driven Development)

> **Single source of truth:** `specs.md` (canonical). `specs.pt.md` is a translation — never edit it independently.
> **This file maps every requirement of `specs.md` to an executable slice** with acceptance criteria. Agents working on a slice MUST read `specs.md` (the referenced sections) and this file, and MUST cite spec IDs (FR/domain/endpoint/KPI) in prompts, code, and commit messages.

---

## 1. How to read this plan

- **Slices** are named `S0`…`S9`, ordered by dependency. Each slice is a goal round.
- **Definition of Done (DoD)** for a slice = its acceptance criteria pass + its KPI gates (if any).
- **Verification** of each slice = a fresh, read-only subagent checks the DoD against the spec section (adversarial — it does not trust the implementer's summary) and returns a per-criterion ✅/❌ + evidence list.
- **Spec changes**: never silently. New decisions → new ADR in `specs.md` Part III §10; then update the traceability tables below and bump the plan revision.

## 2. Execution order (dependency graph)

```
S0 Foundation ──▶ S1 Persistence ──▶ S2 Base config ──▶ S3 Transactions+Balance
                                                          │
S4 Reference data ◀───────────────────────────────────────┘
S5 Recurrence+Forecast ──▶ S6 Deletion rules ──▶ S7 API audit ──▶ S8 Front-end ──▶ S9 Acceptance
```

Every slice must keep `./gradlew test` (and later `npm run build`) green. No slice is "done" while a previous slice's tests fail.

---

## 3. Traceability matrices

### 3.1 Functional Requirements

| ID | Requirement (summary) | Spec ref | Slice | Primary endpoint(s) |
| --- | --- | --- | --- | --- |
| FR01 | Manage wallets (unique name, initial balance, currency, color) | 4.4, 4.9 | **S2** (+S6 delete modes) | `/api/accounts` CRUD |
| FR02 | Manage counterparties | 4.8, 4.9 | **S4** (+S6 delete modes) | `/api/counterparties` CRUD |
| FR03 | One-off transaction (income/expense/transfer; wallet or free text) | 4.1 | **S3** | `/api/transactions` POST/PUT/DELETE |
| FR04 | Manage categories (name + color, unlimited) | 4.9 | **S4** | `/api/categories` CRUD |
| FR05 | Recurring transactions + projection + confirm/skip occurrences | 4.6, 4.7, 4.9 | **S5** (+S6 series deletion) | `/api/recurring-templates*` |
| FR06 | Transaction history w/ pagination + filters | §6 | **S3** | `GET /api/transactions` |
| FR07 | Forecast dashboard: balance evolution + confirm/skip simulation (no persist) | 4.2, 4.4, 4.5 | **S5** (engine) + **S8** (chart UI) | `GET /api/forecast` |
| FR08 | No login locally; architecture anticipates auth | 8.5 | **S0** (filter stub) + **S8** (no login screen) | — |

### 3.2 Non-Functional Requirements

| ID | Requirement | Spec ref | Slice(s) |
| --- | --- | --- | --- |
| NFR01 | Back-end never depends on front-end; pure JSON REST API | 3 | **S3**, audited **S7** |
| NFR02 | Runs local or server without API contract change | 8.1, 8.3 | **S0**, **S8** |
| NFR03 | Forecast 5y (1,825 d) × 300 templates < 300 ms | 3, KPI 01 | **S5** |
| NFR04 | Multi-currency, rate belongs to currency, consolidate in base, alert w/o rate; base rate auto-1 (ADR-015) | 4.4 | **S2** + **S5** |
| NFR05 | Persistence in back-end only (never browser) | 8.5 | **S0**, **S8** |

### 3.3 Domain rules (Part II §4)

| Rule | Topic | Slice | Key acceptance focus |
| --- | --- | --- | --- |
| 4.1 | Transaction closed semantics, validations, completeness (never-empty sides), value > 0, description (ADR-012), cross-currency transfer, counterparty/free-text filling | **S3**, **S4** | Per-type 400s with `code`+`field`; empty side → 400; `value <= 0` → 400; transfer conversion & refusal; `_custom` always populated |
| 4.2 | Per-account balance invariant | **S3** | Transfers net-zero; future/unconfirmed excluded |
| 4.3 | Balance cache recalculation rules (from-zero, atomic, union on edit, audit) | **S3** | All 7 rules; `/api/accounts/recalc` |
| 4.4 | Currencies + persistent base currency; base rate auto-1; deletable rates (ADR-015) | **S2** | Base switch rate recalc; refusal when new base has null rate; base rate fixed 1; `DELETE /api/currencies/{code}/rate`; implicit currency creation |
| 4.5 | Forecast invariants + day-by-day recursion; start-date-aware initial balance + per-account series (ADR-014) | **S5** | Inclusive end date; side-effect-free; d=today matches consolidated balance; past windows place transactions on real dates; `series[]` in response |
| 4.6 | Recurrence model + calendar rules (clamping, lastDayOfMonth, exclusivity, quantity-first via `occurrenceCount`, autoConfirm default true — ADR-013) | **S5** | Deterministic calendar tests (02/29, 01/31, 30/31 cases); count/end-date limit (earliest wins) |
| 4.7 | autoConfirm catch-up at startup (idempotent) | **S5** | Catch-up creates real records; no double-confirm |
| 4.8 | Account vs Counterparty (no INTERNAL/EXTERNAL type) | **S4** | Model matches; no type field |
| 4.9 | Deletion rules (logical/physical; scopes; "Other" reassign; SKIPPED_OCCURRENCE) | **S4** (cat), **S6** | Mode/scope semantics + recalc; never silent deletion |

### 3.4 REST API endpoints (§6)

| # | Endpoint | Slice |
| --- | --- | --- |
| 1–4 | `POST/GET/GET{id}/PUT /api/accounts` | S2 |
| 5 | `DELETE /api/accounts/{id}?mode=logical\|physical` | S6 |
| 6–8 | `POST/GET/PUT+DELETE /api/categories` (delete → "Other" reassign, 4.9.1) | S4 |
| 9–11 | `POST/GET/PUT /api/counterparties` + `DELETE ...?mode=` | S4 (+S6 delete) |
| 12–15 | `POST/GET/PUT/DELETE /api/transactions` | S3 |
| 16–19 | `/api/recurring-templates` CRUD + `DELETE ?scope=&date=` | S5 (+S6 delete) |
| 20 | `POST /api/recurring-templates/{id}/confirm` | S5 |
| 21 | `GET /api/forecast?startDate&endDate` | S5 |
| 22–23 | `GET /api/currencies`, `PUT /api/currencies/{code}` (base rate fixed 1 — ADR-015) | S2 |
| 23a | `DELETE /api/currencies/{code}/rate` (deletable rates; base never deletable — ADR-015) | S2 |
| 24 | `GET/PUT /api/settings` (base currency switch) | S2 |
| 25 | `GET /api/accounts/recalc` (audit recalc-all, 4.3 rule 7) | S3 |

**Contract conventions (§6)** — enforced from S2 onward, **audited in S7**: error envelope `{error, code, field?}`; HTTP 400/404/409 semantics; pagination envelope `{items,page,size,totalItems,totalPages}` (max size 100); monetary values as **decimal strings**; ISO-8601 dates/datetimes; default ordering `date desc, createdAt desc`; transaction filters `dateFrom,dateTo,categoryId,accountId,counterpartyId,q`; `Idempotency-Key` on POST.

### 3.5 KPIs

| KPI | Metric | Slice that delivers | Verification |
| --- | --- | --- | --- |
| 01 | Forecast < 300 ms (5y × 300 templates) | S5 (unit perf test) | Re-run in S9 |
| 02 | Forecast accuracy < 2% (internal audit endpoint, §7 — **not** in public API) | S5 | Manual/CI in S9 |
| 03 | Balance integrity: persisted `balance` == formula, zero divergence | S3 (automated test) | Re-run in S9 |
| 04 | Back-end startup < 8 s (local, SQLite) | S0 | Measured each slice |

### 3.6 Technical constraints & ADRs (§8–§10)

| Ref | Constraint / ADR | Applies to |
| --- | --- | --- |
| 8.1 | Java 25 (LTS), Spring Boot 4.1.x, Spring Data JPA + Hibernate 7.x + Flyway, Jakarta Validation 3.1, Springdoc 3.1.x (ADR-008), Gradle (Kotlin DSL), SQLite + PostgreSQL drivers | S0 |
| 8.3 | `application-local.properties` (SQLite `dineiro.db`) / `application-prod.properties` (PostgreSQL) | S0 |
| 8.4 | Package layout `com.dineiro.{config,controller,service,repository,entity}` + `db/migration` | S0 |
| 8.5 | Single source of truth = SQLite via API; no browser DB; `app.security.enabled=false` filter in local; JWT in prod | S0 (filter), S8 (mode) |
| 8.2, 8.6 | React + TS + Vite, Tailwind, Recharts, Context+Zustand, `ITransactionService`/`RemoteTransactionService`, `VITE_BACKEND_MODE=local\|remote` | S8 |
| ADR-001..007 | Constraints to honor (source of truth; rate on currency; closed semantics; template as transaction mold; startup catch-up; counterparty w/o type; from-zero cache) | S1–S6 (mapped in each slice) |
| ADR-008 | Springdoc 3.x for Spring Boot 4.x (2.6.x incompatible with Spring Framework 7) | S0, S7 |
| ADR-009 | `active` state columns on ACCOUNT/COUNTERPARTY (logical deletion per Domain 4.9) | S1, S2, S4, S6 |
| ADR-010 | Persist TRANSFER destination side (`destination_value`, `destination_currency`) for deterministic recalc (KPI 03) | S3 |
| ADR-011 | `template_id` link on TRANSACTION (catch-up idempotency + series deletion) | S3, S5, S6 |
| ADR-012 | `description` on TRANSACTION (additive API field) | S3, S8 |
| ADR-013 | `autoConfirm` default-on/implied + skip-only UX + `occurrenceCount` duration | S5, S8 |
| ADR-014 | Forecast per-account series + selectable window + start-date-aware initial balance | S5, S8 |
| ADR-015 | Base currency rate auto-1 + deletable rates (base never deletable) | S2, S8 |
| KPI 04 | Startup < 8 s | S0 |

---

## 4. Slice definitions

### S0 — Foundation (backend skeleton)
- **Spec refs:** §8.1, 8.3, 8.4, 8.5, KPI 04; ADR-001, ADR-008.
- **Scope:** `git init` + baseline commit of `specs.md`/`specs.pt.md`/this plan; Gradle project `dineiro-backend/` per §8.4; Spring Boot 4.1.x app with `com.dineiro` packages; `application.properties` + `local`/`prod` profiles; SQLite driver configured; Flyway wired (baseline migration); Springdoc (Swagger UI at `/swagger-ui.html`); `OncePerRequestFilter` honoring `app.security.enabled=false` (local: allow all; prod: require JWT — validation stub for MVP); persistence lives only in the back-end (no browser DB — nothing to do in S0 beyond not adding one).
- **DoD / acceptance:**
  - `./gradlew bootRun` starts in **< 8 s** on the local profile (KPI 04, measured).
  - Context loads; Flyway baseline applies; `/swagger-ui.html` responds.
  - Local profile requires no auth; security filter toggles by property.
- **Verification:** fresh subagent measures startup + checks structure against §8.4.
- **Dependencies:** none. **Blocks:** all.

### S1 — Persistence model
- **Spec refs:** §5 ERD; 4.3 (cache is a column); ADR-002, ADR-006, ADR-007, ADR-009 (active columns).
- **Scope:** Entities for `ACCOUNT` (incl. `balance` cache + `initial_balance` + `active` per ADR-009), `CURRENCY`, `APP_SETTINGS` (singleton), `CATEGORY`, `COUNTERPARTY` (no INTERNAL/EXTERNAL type — ADR-006; `active` per ADR-009), `RECURRING_TEMPLATE` (full source/destination structure — ADR-004), `SKIPPED_OCCURRENCE`, `TRANSACTION` (incl. `is_confirmed`); Flyway migration(s); enums (`INCOME/EXPENSE/TRANSFER`, `DAILY/WEEKLY/MONTHLY/YEARLY`); uniqueness: account name, currency code; decimals stored losslessly (SQLite via `hibernate-community-dialects`, TEXT columns).
- **DoD / acceptance:**
  - Schema matches the ERD field-for-field; migration applies cleanly (local profile).
  - All FK relationships per ERD; `CURRENCY.code` unique; `ACCOUNT.name` unique.
  - Entity tests: round-trip persist/load for every entity.
- **Verification:** subagent diff of entities/migration vs §5 diagram.
- **Dependencies:** S0.

### S2 — Base configuration: accounts, currencies, settings
- **Spec refs:** FR01; 4.4 (all 5 rules); endpoints 1–4, 22–25; contract conventions.
- **Scope:** Accounts CRUD (create/list incl. `includeInactive`, get, update — `initial_balance` edit triggers recalc per 4.3 rule 3; plain delete deferred to S6); `CURRENCY` implicit creation on first use (rule 5), `PUT /api/currencies/{code}` sets rate; `GET/PUT /api/settings` base currency with rate recalculation `new_rate(m)=rate(m)÷rate(B')` and refusal (400) if new base rate null (rule 2); `GET /api/accounts/recalc` recalc-all (with zero transactions it must equal `initial_balance`); contract conventions active (decimal strings, error envelope, pagination).
- **DoD / acceptance:**
  - Base switch recalculates persisted rates; new base rate = 1; null-rate switch refused with `code`+message per spec.
  - First account in USD creates `CURRENCY(USD, null)` implicitly.
  - Account name uniqueness → 409; missing id → 404; validation → 400.
  - KPI 03 sanity: `balance == initial_balance` for every account with no transactions.
- **Verification:** subagent runs scenario tests against each 4.4 rule.
- **Dependencies:** S1.

### S3 — Transactions + balance engine (the heart)
- **Spec refs:** FR03, FR06; NFR01; 4.1 (all), 4.2 (all), 4.3 (rules 1–7); endpoints 12–15, 25; KPI 03; ADR-003, ADR-007, ADR-010 (destination side persisted).
- **Scope:** One-off transaction create/update/delete with closed semantics and per-type validations (INCOME→internal destination; EXPENSE→internal source; TRANSFER→both internal, distinct); `_custom` free text always populated (counterparty selection also sets it); cross-currency transfer conversion `base = value×rate(source)`, `destination = base÷rate(dest)` with 400 refusal if any rate null; destination side persisted (ADR-010); per-account balance cache with **from-zero** recalculation after every write, atomic (same DB transaction), union of old+new accounts on edit, only confirmed `date<=today`; `GET /api/transactions` with pagination + filters (FR06); `GET /api/accounts/recalc` full audit; KPI 03 automated test (persisted == derived, zero divergence, incl. transfers net-zero on totals).
- **DoD / acceptance:**
  - Every 4.1 validation returns the exact spec messages + `code` + `field`.
  - Edit scenarios (account change, type change, past→future, value change) recalc the right account unions.
  - Transfer atomically applies both sides; cross-currency math verified with known rates.
  - KPI 03 test passes with zero divergence; transfer never double-counts totals.
- **Verification:** adversarial subagent walks 4.1/4.2/4.3 rule-by-rule against API + code; runs KPI 03 test.
- **Dependencies:** S2.

### S4 — Reference data: categories & counterparties
- **Spec refs:** FR02, FR04; 4.8 (all); 4.9.1 (category delete → "Other"); endpoints 6–11.
- **Scope:** Category CRUD (unlimited); default "Other" category auto-created on first use, never deletable; category delete reassigns transactions AND recurring templates to "Other" (4.9.1); Counterparty CRUD (no type field); counterparty selection in transaction creation populates both FK and `_custom` (4.1 filling rule); list with `includeInactive`.
- **DoD / acceptance:**
  - "Other" exists/created, undeletable; deleting a category leaves every transaction intact, re-categorized.
  - Counterparty has no INTERNAL/EXTERNAL type (ADR-006).
  - Creating a transaction with a saved counterparty populates `counterparty_id` + `_custom`.
- **Verification:** subagent scenario tests vs 4.8 and 4.9.1.
- **Dependencies:** S3.

### S5 — Recurrence + forecast engine
- **Spec refs:** FR05, FR07; NFR03; KPI 01, KPI 02; 4.5 (all), 4.6 (all), 4.7 (all); endpoints 16–21; ADR-004, ADR-005.
- **Scope:** Recurring template CRUD (same source/destination structure + validations as transactions — ADR-004); deterministic occurrence generation per 4.6 (DAILY/WEEKLY/MONTHLY/YEARLY, clamping 01/31→02/28, 02/29→02/28, 30/31 rules, `lastDayOfMonth`, exclusive `end_date`, quantity preference); forecast engine per 4.5 (inclusive `[start,end]`, day-by-day recursion, in-memory instances with `willBeAutoConfirmed`, consolidation with 1:1 fallback + `MISSING_EXCHANGE_RATE` warning, idempotent & side-effect-free); startup catch-up per 4.7 (idempotent, all due since last run, one record per occurrence); on-demand confirm endpoint with optional `occurrenceDate`; `SKIPPED_OCCURRENCE` honored by catch-up (never regenerate/confirm); internal KPI 02 audit endpoint (daily % difference — not in public API).
- **DoD / acceptance:**
  - Calendar table test passes for all §4.6 cases; two runs with same data produce identical dates.
  - Forecast never persists; repeated GETs are identical (idempotent).
  - d=today matches real consolidated balance (KPI 02 sanity); warning emitted for missing rates.
  - Catch-up: reopen app after N days → all due occurrences confirmed exactly once; skipped dates never confirmed.
  - **KPI 01 perf test**: 1,825 days × 300 templates < 300 ms.
- **Verification:** subagent runs calendar matrix + idempotency + catch-up scenarios; perf test result recorded.
- **Dependencies:** S3, S4.

### S6 — Deletion rules (4.9)
- **Spec refs:** FR01/FR02/FR05 (deletion parts); 4.9.2, 4.9.3, 4.9.4, 4.9.5; endpoints 5, 11, 19.
- **Scope:** Account delete `mode=logical|physical` (inactive hides from lists/charts/forecast, keeps data, `includeInactive` filter; physical deletes account + its transactions + recalc of all other affected); Counterparty delete modes (logical → inactive, FKs kept; physical → deletes referencing transactions + recalc, template FK nulled, `_custom` kept); Template delete scopes (`occurrence` → delete/discard + `SKIPPED_OCCURRENCE` record; `series-from` → terminate series with `end_date` = day before; `all` → template + generated transactions + recalc); the same logical/physical + scope choices available at every deletion point (4.9.5).
- **DoD / acceptance:**
  - Every mode/scope scenario per 4.9, each with balance recalculation verified.
  - Inactive account excluded from totals/forecast; `includeInactive=true` restores it.
  - Skipped occurrence never regenerated, even after restart (catch-up interaction).
  - No silent deletion: delete without `mode` (when history exists) → 400.
- **Verification:** subagent walks 4.9 rules with integration scenarios incl. recalc checks.
- **Dependencies:** S5.

### S7 — API contract audit & hardening
- **Spec refs:** §6 (entire); NFR01.
- **Scope:** Full contract conformance pass: error envelope on every error (code+field where applicable); 400/404/409 semantics; pagination envelope + caps (size ≤ 100); decimal-string monetary serialization everywhere; ISO-8601 formats; default ordering; all FR06 filters; `Idempotency-Key` on all POSTs (re-send → 200 same resource, no duplicate); OpenAPI generation reflects the real contract.
- **DoD / acceptance:**
  - A contract test suite (per-endpoint) passes; a fresh subagent diffing §6 vs. actual OpenAPI finds **zero** gaps.
  - NFR01: back-end has no front-end dependency (dependency audit).
- **Verification:** adversarial subagent + OpenAPI diff + idempotency tests.
- **Dependencies:** S6.

### S8 — Front-end (Web first)
- **Spec refs:** FR07 (dashboard UI); FR08 (no login local); 8.2, 8.5, 8.6; ADR-001.
- **Scope:** Vite + React + TypeScript project; Tailwind; Recharts; Zustand + Context DI; `ITransactionService`/`RemoteTransactionService` (Axios) with conditional JWT interceptor per `VITE_BACKEND_MODE=local|remote`; no browser persistence (no IndexedDB/Dexie); screens: wallets, transactions (create/edit + list w/ filters), categories, counterparties, recurring templates (+ confirm/skip), forecast dashboard (line chart, base currency, warnings, **confirm/skip simulation without persisting**), settings (base currency change); deletion flows surface affected-record counts + logical/physical/scope choice (4.9); inactive filtering.
- **DoD / acceptance:**
  - Runs against local back-end (`VITE_BACKEND_MODE=local`); all data flows through the API (NFR05, ADR-001).
  - Forecast simulation changes only the displayed result.
  - No login screen in local mode; interceptor attaches JWT only in remote mode.
- **Verification:** subagent code review vs 8.2/8.5/8.6 + manual walkthrough against running back-end.
- **Dependencies:** S7 (can start against S3 API in parallel if desired — flag for planning).

### S9 — Acceptance & KPI harness
- **Spec refs:** §7 KPIs; §9 KPI 04.
- **Scope:** Final end-to-end run of KPI 01 (perf), KPI 02 (accuracy audit tooling + documented manual procedure), KPI 03 (integrity test in CI), KPI 04 (startup measurement script); full traceability audit: every row of the matrices in §3 verified against the implementation; `SPEC-TRACE` green.
- **DoD / acceptance:** All KPIs pass; compliance matrix 100% (or explicitly waived with an ADR).
- **Verification:** independent subagent audit.
- **Dependencies:** S8.

---

## 5. Conventions (agents must follow)

1. **Cite spec IDs** in every prompt, commit, and test name — e.g. `Kpi03BalanceIntegrityTest`, `Domain43EditUnionRecalcTest`, `fr05-forecast-...`.
2. **One slice per goal round.** At the end of a round: tests green, verification subagent report stored (e.g. `docs/verification/S5.md`), commit with `feat: ... (S5 — Domain 4.5–4.7, KPI 01)`.
3. **Verification is adversarial**: implementer ≠ verifier; verifier reads only spec + code.
4. **Spec changes** require an ADR in `specs.md` §10 first, then update §3 tables and this revision counter.
5. **No silent deviations**: if Spring Boot 4.1.x / Java 25 / a driver is unavailable at build time, stop and propose an ADR (e.g. pin to the newest available 4.0.x) instead of quietly using something else.

---

**Plan revision:** v6 — review-fix round: NFR05→NFR04 / NFR06→NFR05 renumbering (SPEC-EDIT); ADR-012 (`description` on TRANSACTION), ADR-013 (`autoConfirm` default-on + skip-only UX + `occurrenceCount`), ADR-014 (forecast per-account series + start-date-aware initial balance), ADR-015 (base rate auto-1 + deletable rates). v5 — ADR-011 applied (`template_id` on TRANSACTION for Domain 4.7 idempotency + 4.9.4 series deletion; §3.6 + S3/S5/S6 refs updated). v4 — ADR-010 applied (TRANSFER destination side persisted for deterministic recalc; §3.6 + S3 scope updated). v3 — ADR-009 applied (`active` columns on ACCOUNT/COUNTERPARTY for Domain 4.9 logical deletion; §3.6 + S1 scope updated). v2 — ADR-008 applied (Springdoc 3.1.x for Spring Boot 4.x; §3.6 + S0/S7 refs updated). v1 — generated from `specs.md` (657 lines) on first pass. Bump on every spec change.
