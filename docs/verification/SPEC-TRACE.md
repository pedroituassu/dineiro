# Dineiro — SPEC-TRACE (S9 acceptance · traceability matrix, §3 of IMPLEMENTATION-PLAN.md)

> Status: **GREEN** — every requirement row verified against the implementation, its tests, and the per-slice adversarial verification reports (`docs/verification/S1.md` … `S8.md`). Slice commits: `13d24b2` … `71b933f`.
> Final evidence: full suite **120 tests / 0 failures / 0 errors**; KPIs 01–04 all PASS (below).

## 3.1 Functional Requirements

| ID | Requirement | Slice | Evidence |
| --- | --- | --- | --- |
| FR01 | Manage wallets (unique name, initial balance, currency, color) | S2 (+S6 delete) | `AccountService`/`AccountController`; `AccountApiTest`, `AccountDeleteApiTest` (logical/physical modes) |
| FR02 | Manage counterparties | S4 (+S6 delete) | `CounterpartyService`/`Controller`; `CounterpartyApiTest`, `CounterpartyDeleteApiTest` |
| FR03 | One-off transaction (closed semantics; wallet or free text) | S3 | `TransactionService`; `TransactionApiTest` (exact spec messages, filling rule, cross-currency) |
| FR04 | Manage categories (name + color, unlimited) | S4 | `CategoryService`/`Controller`; `CategoryApiTest` (incl. "Other" invariants) |
| FR05 | Recurring transactions + projection + confirm/skip occurrences | S5 (+S6 delete) | `RecurringTemplateService`, `OccurrenceGenerator`, catch-up; `RecurringTemplateApiTest`, `CatchUpTest`, `TemplateDeleteApiTest`, S8 UI |
| FR06 | Transaction history w/ pagination + filters | S3 | `TransactionListApiTest` (all 6 filters + ordering + envelope) |
| FR07 | Forecast dashboard + confirm/skip simulation (no persist) | S5 (engine) + S8 (UI) | `ForecastApiTest` (invariants, idempotence, KPI 02 sanity, simulation); `Dashboard.tsx` (Recharts + display-only simulation) |
| FR08 | No login locally; auth anticipated | S0 (filter) + S8 | `LocalSecurityFilter` (app.security.enabled toggle); `client.ts` conditional JWT; no login screen |

## 3.2 Non-Functional Requirements

| ID | Requirement | Slice(s) | Evidence |
| --- | --- | --- | --- |
| NFR01 | Back-end never depends on front-end; pure JSON REST | S3, S7 | `ContractConformanceTest` (OpenAPI covers all 16 §6 rows); S7 dependency audit (no front-end artifacts) |
| NFR02 | Runs local or server without API contract change | S0, S8 | `application-local.properties` (SQLite) / `application-prod.properties` (PostgreSQL); same controllers |
| NFR03 | Forecast 5y × 300 templates < 300 ms | S5 | **KPI 01: 103 ms** (final run) |
| NFR04 | Multi-currency; rate on currency; base consolidation; alert w/o rate; base rate auto-1 (ADR-015) | S2 + S5 | `SettingsService`, `CurrencyService`, `ForecastService` (1:1 fallback + `MISSING_EXCHANGE_RATE`); tests |
| NFR05 | Persistence only in back-end | S0, S8 | SQLite via API (ADR-001); no browser DB (S8 audit: no IndexedDB/Dexie) |

## 3.3 Domain rules (Part II §4)

| Rule | Topic | Slice | Evidence |
| --- | --- | --- | --- |
| 4.1 | Closed semantics, validations, cross-currency transfer, filling rule | S3, S4 | `TransactionValidations` (exact messages); `TransactionApiTest`; ADR-003 |
| 4.2 | Per-account balance invariant | S3 | `BalanceRecalculationService`; `BalanceIntegrityKpi03Test` (net-zero transfers) |
| 4.3 | Balance cache recalculation rules (1–7) | S3 | KPI 03 (from-zero, union on edit, audit recalc); ADR-007 |
| 4.4 | Currencies + persistent base currency | S2 | `SettingsBaseSwitchTest`, `SettingsRefusalTest`, `CurrencyApiTest`; ADR-002 |
| 4.5 | Forecast invariants + day-by-day recursion | S5 | `ForecastApiTest` (inclusive end, idempotence, KPI 02 sanity, warnings, net-zero, simulation) |
| 4.6 | Recurrence model + calendar rules | S5 | `OccurrenceCalendarTest` (8 matrix cases, determinism); ADR-004 |
| 4.7 | autoConfirm catch-up at startup (idempotent) | S5 | `CatchUpTest`; `AutoConfirmCatchUpRunner`; ADR-005/011 |
| 4.8 | Account vs Counterparty (no type) | S4 | ADR-006; entity/response/DTO; `CounterpartyApiTest` |
| 4.9 | Deletion rules (all modes/scopes) | S4 (cat), S6 | `AccountDeleteApiTest`, `CounterpartyDeleteApiTest`, `TemplateDeleteApiTest`, `CategoryApiTest`; no-silent-deletion 400s |

## 3.4 REST API endpoints (§6) — 25/25 rows

All 16 path+method rows verified by `ContractConformanceTest` (OpenAPI) and the per-endpoint API tests. Idempotency-Key on all POSTs (`IdempotencyApiTest`); internal KPI 02 audit at `/api/internal/kpi02-audit` (not in the public table). Additive extensions documented: forecast simulation params, `GET /api/recurring-templates/{id}/occurrences`, `templateId` transaction filter, `?includeInactive` — none alter the §6 contract.

## 3.5 KPIs — ALL PASS

| KPI | Target | Final measurement | Method |
| --- | --- | --- | --- |
| 01 | Forecast 1,825 d × 300 templates < 300 ms | **103 ms** | `Kpi01ForecastPerformanceTest` (suite; also independently re-run by the S5 verifier) |
| 02 | Forecast accuracy < 2% (d=today vs real) | **0% divergence** | `kpi02Audit` + `ForecastApiTest.kpi02AuditReportsZeroDifferenceOnToday`; manual procedure: `GET /api/internal/kpi02-audit?date=today` |
| 03 | Balance == formula, zero divergence | **zero divergence** | `BalanceIntegrityKpi03Test` (8 scenarios, independent formula, audit repair) |
| 04 | Back-end startup < 8 s (local, SQLite) | **4968–5489 ms** (measured every slice) | `scripts/measure_kpi04.sh` (warm daemon, `/api/settings` probe) |

KPI 02 manual procedure (documented for §7): start the app in local mode, `curl http://localhost:8080/api/internal/kpi02-audit?date=<today>` → `differencePercent` must be < 2 (0 with defined rates; the endpoint is internal and not part of the public §6 API).

## 3.6 Technical constraints & ADRs — all honored

| Ref | Constraint / ADR | Evidence |
| --- | --- | --- |
| 8.1 | Java 25, Spring Boot 4.1.x, JPA/Hibernate 7, Flyway, Jakarta Validation, Springdoc 3.1.x (ADR-008), Gradle Kotlin DSL, SQLite/PostgreSQL drivers | `build.gradle.kts`, vendored JDK 25, S0 verification |
| 8.3 | local (SQLite `dineiro.db`) / prod (PostgreSQL) profiles | `application-{local,prod}.properties` |
| 8.4 | Package layout `com.dineiro.{config,controller,service,repository,entity,dto,exception}` + db/migration | repo structure, S0 verification |
| 8.5 | SQLite = single source of truth via API; `app.security.enabled` filter; no browser DB | ADR-001; `LocalSecurityFilter`; S8 audit |
| 8.2, 8.6 | React+TS+Vite, Tailwind, Recharts, Zustand+Context DI, `ITransactionService`/`RemoteTransactionService`, `VITE_BACKEND_MODE` | `dineiro-frontend/`; S8 verification |
| ADR-001..011 | All ADRs documented in `specs.md` §10 and honored | `specs.md` §10 (001–011); per-slice verification reports |

---

**SPEC-TRACE: GREEN** — 100% of the §3 matrices verified; all KPIs pass; final suite 120/0/0.
