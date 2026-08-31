# Dineiro — Review Triage (`review.md` → actions)

> **Purpose:** pre-classification of every issue in `review.md` before any code changes.
> **How to use:** the implementing session MUST verify each row against `specs.md` and the actual code before acting (the reviewer is fallible — see "Traps" below). Then fill the **Final status** column (`BUG-fixed` / `SPEC-CHANGE-ADRed` / `SPEC-EDIT-done` / `ALREADY-OK` + short evidence) and bump the revision footer.
> **Canonical spec:** `specs.md`. Plan: `IMPLEMENTATION-PLAN.md`. Review source: `review.md`.

## Legend

| Class | Meaning | Protocol |
| --- | --- | --- |
| **BUG** | The spec requires X, the code/UI does Y | Fix code + add regression test (name by spec ID). No spec change. |
| **SPEC-CHANGE** | The review asks for something `specs.md` does NOT define | Amend `specs.md` FIRST (new ADR in Part III §10 + consistent section edits), update `IMPLEMENTATION-PLAN.md` §3 traceability, then implement. |
| **SPEC-EDIT** | Renumbering / consistency fix only | Edit spec + plan references. No behavioral change. |
| **ALREADY-OK** | Item contradicts the spec or is already satisfied | Record decision with evidence; no change. |

---

## 1. Product Level (Part I)

### FR01 — Manage wallets

| Review item | Expected class | Spec refs | Evidence / note | Action | Final status |
| --- | --- | --- | --- | --- | --- |
| FR01.1 Forecast line color doesn't follow wallet color | BUG | FR01; §5 `ACCOUNT.color` ("for charts"); FR07 | Wallet color exists in the model and is meant for charts; dashboard ignores it. Full effect lands with per-wallet lines (FR07.4). | Front-end: color per wallet line (and combined line default) | **BUG-fixed** — `Dashboard.tsx` renders one `<Line dataKey={accountId} stroke={color}>` per wallet from the ADR-014 `series` (each series carries `ACCOUNT.color`), plus the combined `total` line in the default indigo. |
| FR01.2 Can't physically delete wallet (FK constraint surfaces: `SQLITE_CONSTRAINT_FOREIGNKEY`) | BUG | Domain 4.9.2; §6 endpoint 5 (`DELETE /api/accounts/{id}?mode=`); Domain 4.3 recalc | Spec: physical delete removes account + its transactions + recalculates other affected accounts, atomically — the FK error must never reach the client. | Back-end: implement 4.9.2 logical/physical fully (cascade + recalc in one DB transaction) | **BUG-fixed** — `AccountService.delete` (logical + physical + no-history) now also removes recurring templates referencing the account (with their generated transactions and skipped occurrences) in the SAME DB transaction and recalcs all other affected accounts — the SQLite FK error never surfaces. Regression: `Domain492AccountPhysicalDeleteWithTemplateTest` (2 scenarios). Interpretation recorded: templates cannot survive without their account (ADR-004 mold); otherwise the FK constraint would surface — exactly the reported bug. |

### FR03 — One-off transactions

| Review item | Expected class | Spec refs | Evidence / note | Action | Final status |
| --- | --- | --- | --- | --- | --- |
| FR03.1 No currency option when creating a Transaction | BUG | Domain 4.1 (currency field, optional); FR03 | Field exists in the contract; UI omits it. | Front-end: currency selector (optional; inherits source wallet currency when empty) | **BUG-fixed** — `Transactions.tsx` adds an optional currency selector ("inherit wallet" default) fed by wallet currencies + `/api/currencies`. |
| FR03.2 Can't select an internal Wallet as destination → TRANSFER impossible | BUG | Domain 4.1 (source/destination = Internal Wallet OR free text; TRANSFER requires both wallets); ADR-003 | Destination wallet selection is required for TRANSFER (and allowed generally). | Front-end: destination = wallet-select OR free text | **BUG-fixed** — `Transactions.tsx` renders a destination wallet select for TRANSFER (and INCOME), distinctness enforced in the form guard. |
| FR03.3 Can create a Transaction with no source (Income) or no destination (Expense) | BUG | Domain 4.1 (source/destination = wallet OR free text — never empty; closed-semantics table); Domain 4.3 rule 2 | Spec allows free text for the non-wallet side, but a side must exist. Enforce: INCOME → destination wallet required, source required (wallet\|counterparty\|free text); EXPENSE → source wallet required, destination required (counterparty\|free text); TRANSFER → both wallets, distinct. | Back-end validation + front-end form constraint; exact spec 400 messages | **BUG-fixed** — `TransactionValidations.validateCompleteness` (exact messages `SOURCE_REQUIRED`/`DESTINATION_REQUIRED`, spec §4.1) applied to transactions AND templates (ADR-004); filling rule runs before the check so a saved counterparty satisfies it; UI guards with inline errors. Regression: `Domain41ValidationTest`. |
| FR03.4 Can create a Transaction with negative value | BUG | Domain 4.1 (`value` Decimal); FR03 | Direction is encoded in `type`; `value` must be a positive magnitude. | Back-end validation `value > 0` + UI guard | **BUG-fixed** — `TransactionValidations.validatePositiveValue` (`INVALID_VALUE`, field `value`, 400) on transactions + templates; UI blocks `<= 0`. Regression: `Domain41ValidationTest.negativeValueRefusedOnTransaction/Template`. |
| FR03.5 Should be able to delete a Transaction (review claims it's not in specs.md) | BUG | §6 endpoint 15 (`DELETE /api/transactions/{id}`); Domain 4.3 rule 3; Domain 4.9.5 | The endpoint IS in the spec — the gap is the missing UI button. Never silent deletion: show affected-count confirmation. | Front-end: delete button + confirm dialog; back-end already required to recalc (verify) | **BUG-fixed** — delete button per row + confirmation dialog showing the affected count (1) and recalc note (Domain 4.9.5); back-end delete + recalc verified by `TransactionApiTest.deleteReturns204AndRecalculates`. Trap 1 confirmed: endpoint exists in §6. |
| FR03.6 Income free text overwrites the selected wallet (free text should be Source, wallet should be Destination) | BUG | Domain 4.1 (INCOME: `destination_account_id` required — Internal Wallet; source = counterparty or free text) | UI swaps/overwrites labels and values for INCOME. | Front-end: correct field mapping per type (wallet = destination for INCOME; free text = source) | **BUG-fixed** — `Transactions.tsx` maps per type: INCOME wallet select → `destinationAccountId`, free text → `sourceCustom`; labels say "Destination (wallet, required)" / "Source (counterparty \| free text)". Same mapping on the template form. |
| FR03.7 Add a `description` field for Transaction | SPEC-CHANGE | §5 `TRANSACTION`; Domain 4.1 field list; §6 examples | Not in the model today. | **ADR-012** (Context→Decision→Consequences) + entity/API/UI + spec edits (4.1, §5, §6 optional) | **SPEC-CHANGE-ADRed** — ADR-012 added in `specs.md` §10; `description` column (migration V6), `TransactionRequest/Response`, form input + table column, `Adr012DescriptionTest`. |

### FR05 — Recurring transactions

| Review item | Expected class | Spec refs | Evidence / note | Action | Final status |
| --- | --- | --- | --- | --- | --- |
| FR05.1 Recurring Income fails ("For INCOME transactions, the Destination must be an internal account") — no destination selector | BUG | Domain 4.6 (template = same source/destination structure as a transaction); ADR-004; Domain 4.1 | Template form must expose the same origin/destination fields as the transaction form. | Front-end: full source/destination options on recurring form | **BUG-fixed** — `Templates.tsx` exposes the full per-type source/destination structure (INCOME destination wallet + source text/counterparty; TRANSFER both wallets). |
| FR05.2 Can create a Recurring Expense with no destination | BUG | Domain 4.6; Domain 4.1 | Same per-type rule enforcement as FR03.3, applied to templates. | Back-end + front-end validation parity with transactions | **BUG-fixed** — completeness + positive value enforced in `RecurringTemplateService.buildTemplate` (shared `TransactionValidations`); UI guard. Regression: `Domain41ValidationTest.template*`. |
| FR05.3 Can't select a destination → Recurring TRANSFER impossible | BUG | Domain 4.6; ADR-004 ("TRANSFER recurrences are supported") | Recurring transfer requires both internal wallets selectable. | Front-end: destination wallet select for TRANSFER templates | **BUG-fixed** — `Templates.tsx` destination wallet select for TRANSFER (distinctness guarded). |
| FR05.4 Can't select End Date; recurrence should be defined by quantity first (X Days/Weeks/Months/Years), end date second/optional, or infinite | BUG | Domain 4.6 occurrence generation items 2–3 (quantity preference; exclusive `end_date` optional); template attributes (`end_date` optional) | The spec already mandates quantity-first; UI has neither quantity nor end date. Flow: start date always asked → duration = X days/weeks/months/years OR end date OR infinite (no end date). | Back-end: accept quantity/count; Front-end: full duration flow | **BUG-fixed (+ADR-013)** — `occurrenceCount` on the template (entity/API/generator; earliest limit wins with `endDate`), UI duration flow: start date always asked → "X {interval}s" OR "until end date" OR "infinite". Regression: `Adr013AutoConfirmAndOccurrenceCountTest` (count limit, earliest-limit, invalid count). |
| FR05.5 Automatic confirmation should be implied (no checkbox) | SPEC-CHANGE | Domain 4.6 (`autoConfirm`); Domain 4.7 | Spec defines the boolean + catch-up; review wants it default-on/implied in the UI. | **ADR**: `autoConfirm` defaults true, UI hides the checkbox; keep semantics of 4.7 | **SPEC-CHANGE-ADRed** — ADR-013: `autoConfirm` defaults TRUE when omitted (`RecurringTemplate` default + `buildTemplate`); checkbox removed from `Templates.tsx`; hint text explains implied auto-confirmation. |
| FR05.6 No need to confirm an occurrence — only skip it | SPEC-CHANGE | Domain 4.6 (manual confirm + `willBeAutoConfirmed`); Domain 4.7 (on-demand endpoint); Domain 4.9.4 (`SKIPPED_OCCURRENCE`) | Review simplifies MVP UX to auto-confirm + skip-only. Keep `POST /api/recurring-templates/{id}/confirm` in the API contract unless the ADR explicitly removes it. | **ADR**: skip-only UI; catch-up confirms automatically | **SPEC-CHANGE-ADRed** — ADR-013: skip-only UX — "Confirm due" button removed from `Templates.tsx`; Dashboard simulation cycles off↔skip (store `toggleSimulation`); `POST .../confirm` endpoint KEPT in the §6 contract (unchanged; `RecurringTemplateApiTest` still covers it). |

### FR07 — Forecast dashboard

| Review item | Expected class | Spec refs | Evidence / note | Action | Final status |
| --- | --- | --- | --- | --- | --- |
| FR07.1 Line color doesn't follow wallet color | BUG | FR01; §5 `ACCOUNT.color` | Same root cause as FR01.1. | See FR01.1 | **BUG-fixed** — see FR01.1 (per-wallet `<Line stroke={color}>` from `series[].color`). |
| FR07.2 Should select start date (default: current date) | BUG | Domain 4.5 (`startDate`, default today); §6 `GET /api/forecast?startDate&endDate` | Param exists; UI missing. | Front-end: start-date picker, default today | **BUG-fixed** — `Dashboard.tsx` start-date picker (default today) driving `GET /api/forecast?startDate`. |
| FR07.3 Should select end date | BUG | Domain 4.5 (`endDate`); §6 | Param exists; UI missing. | Front-end: end-date picker | **BUG-fixed** — `Dashboard.tsx` end-date picker + horizon quick-select (end = start + X). |
| FR07.4 Separate line per wallet + one combined line | SPEC-CHANGE | Domain 4.5 (consolidates to `total_balance(d)` only); §6 forecast example (`points[].totalBalance`) | Response shape has no per-account series today. Backward compatible: keep `points[].totalBalance`, add per-wallet series. | **ADR**: forecast response gains per-account series; front-end renders per-wallet lines + combined | **SPEC-CHANGE-ADRed** — ADR-014: `ForecastResponse.series[]` (`accountId/name/color/currency/points`), `points[].totalBalance` kept; `ForecastService` emits the series; `Dashboard.tsx` renders one line per wallet + combined "Total". Regression: `Adr014ForecastPerAccountSeriesTest`; §6 example updated. |
| FR07.5 Current balance per wallet and combined | BUG (UI) | Domain 4.2/4.3 (balance cache); §6 `GET /api/accounts` | Data already served by the API; dashboard must display it. | Front-end: current balances (per wallet + total) | **BUG-fixed** — "Current balances" panel on `Dashboard.tsx`: per-wallet balance (native currency, colored dot) + consolidated total in base currency, both backend-computed from the forecast's day-0 series/total (no client-side consolidation logic, §8.5). |

### NFR (Part I §3)

| Review item | Expected class | Spec refs | Evidence / note | Action | Final status |
| --- | --- | --- | --- | --- | --- |
| NFR05.1 "Should be NFR04 as old NFR04 was moved" | SPEC-EDIT | §3 NFR table; note under §3 (ex-NFR04 → §8.1); `IMPLEMENTATION-PLAN.md` §3.2 | The NFR sequence has a hole (NFR04 was moved to Part III). Decide: renumber NFR05→NFR04 and NFR06→NFR05 (recommended, keeps sequence contiguous) or leave NFR06. Apply consistently across specs.md + plan. | Renumber + fix all references | **SPEC-EDIT-done** — NFR05→NFR04 (Currency Modeling), NFR06→NFR05 (Persistence) in `specs.md` §3 (note reworded: "the old NFR04 (API documentation)… ex-NFR04"); refs fixed in §8.5, ADR-001, `IMPLEMENTATION-PLAN.md` §3.2 + S8, `docs/verification/SPEC-TRACE.md`. |
| NFR05.2 Conversion rate for the base currency itself should not be needed | SPEC-CHANGE | Domain 4.4 rule 4 (null rate → alert + 1:1 fallback); Domain 4.4 rule 2 (`new_rate(B')=1`) | Base currency's own rate must be **1, defined automatically, never null**; no alert for it. | **ADR**: base rate auto-1; 4.4 wording edits | **SPEC-CHANGE-ADRed** — ADR-015: base rate always 1 (auto-created on first access via `CurrencyService.list()` + `AccountService.ensureCurrency`); `PUT /api/currencies/{base}` refused (`BASE_RATE_FIXED`); no missing-rate alert for the base. Regression: `Adr015BaseRateAutoOneAndDeletableRatesTest`. |
| NFR05.3 Should be able to delete a conversion rate | SPEC-CHANGE | Domain 4.4; §6 endpoints 22–23 (`GET /api/currencies`, `PUT /api/currencies/{code}`) | No delete-rate capability today. Base currency rate must NOT be deletable. | **ADR** + contract change (e.g., `PUT` accepting null to clear, or `DELETE /api/currencies/{code}/rate`); UI in settings | **SPEC-CHANGE-ADRed** — ADR-015: new §6 endpoint `DELETE /api/currencies/{code}/rate` (204; 400 `BASE_RATE_FIXED` for the base; 404 unknown); `SettingsPage.tsx` "Delete rate" button (hidden for the base, whose rate shows fixed "1"); `ContractConformanceTest` updated. |

---

## 2. Domain Level (Part II §4)

| Review item | Expected class | Spec refs | Evidence / note | Action | Final status |
| --- | --- | --- | --- | --- | --- |
| 4.3.1 "A transfer is an entity with two sides" but a Transaction with no source/destination is possible | BUG | Domain 4.3 rule 2; Domain 4.1 | Same root cause as FR03.3 — closed semantics are not enforced. | See FR03.3 (shared backend fix) | **BUG-fixed** — see FR03.3: completeness rule enforced in the shared `TransactionValidations` for transactions and templates; `Domain41ValidationTest`. |
| 4.4.1 Exchange rate base↔base should be 1 and defined automatically, not manually | SPEC-CHANGE | Domain 4.4 rules 2, 4 | Same as NFR05.2. | See NFR05.2 (shared ADR + fix) | **SPEC-CHANGE-ADRed** — see NFR05.2 (ADR-015, `BASE_RATE_FIXED`, auto-1). |
| 4.5.1 Can't set Forecast start date on front-end | BUG | Domain 4.5; §6 | Same as FR07.2. | See FR07.2 | **BUG-fixed** — see FR07.2 (start-date picker). |
| 4.5.2 Can't set custom Forecast end date on front-end | BUG | Domain 4.5; §6 | Same as FR07.3. | See FR07.3 | **BUG-fixed** — see FR07.3 (end-date picker). |
| 4.5.3 Forecast initial balance should be balance on start date | BUG | Domain 4.5 recursion: `forecast_initial_balance(account) = balance(account)` and `balance(account, start_date−1) = forecast_initial_balance(account)`; Domain 4.3 (confirmed `date <= today`) | Back-end must honor `startDate`: initial balance = balance as of `start_date−1` (confirmed ≤ `start_date−1`). When start = today, this equals the current cache — so today must remain the default and must keep matching KPI 02. | Back-end: startDate-aware initial balance + regression test | **BUG-fixed** — `ForecastService` computes `forecast_initial_balance(account) = balance(account, start_date − 1)` from zero (initial + Σ confirmed impacts `date <= start_date−1`); day impacts cover the whole `[start,end]` window (past dates land on their real dates); start=today ≡ cache (KPI 02 intact). Wording of §4.5 "Initial balance" updated under ADR-014. Regression: `Domain45StartDateInitialBalanceTest` (past window, future start, today). |
| 4.6.1 Can't select Recurring Transaction destination → error on Recurring Income/Transfer | BUG | Domain 4.6; ADR-004 | Same as FR05.1/5.2/5.3. | See FR05 rows | **BUG-fixed** — see FR05.1/5.2/5.3 (full template form). |
| 4.6.2 Spec item 2 requires quantity-based recurrence; front-end has neither quantity nor end date | BUG | Domain 4.6 occurrence generation items 2–3 | Same as FR05.4. | See FR05.4 | **BUG-fixed** — see FR05.4 (`occurrenceCount` + duration flow). |
| 4.9.1 Can't delete a Transaction in front-end | BUG | §6 endpoint 15; Domain 4.9.5 | Same as FR03.5. | See FR03.5 | **BUG-fixed** — see FR03.5 (delete button + affected-count dialog). |

---

## 3. Traps (verify before acting — do not apply review.md literally here)

1. **FR03.5 / 4.9.1 — "Transaction delete is not in specs.md"** is factually wrong: `DELETE /api/transactions/{id}` is in §6 (endpoint 15). The real gap is the missing front-end button → classify **BUG**, not SPEC-CHANGE. → **Confirmed and applied** (Final status BUG-fixed above; backend delete + recalc already existed and is covered by `TransactionApiTest.deleteReturns204AndRecalculates`).
2. **FR03.3 / 4.3.1 — "can create with no source/destination"** does NOT mean free text is forbidden on INCOME/EXPENSE. The spec explicitly allows free text for the non-wallet side (4.1). The bug is that a side can be *empty*. Enforce "wallet OR free text/counterparty — never nothing", per the closed-semantics table. → **Confirmed and applied** (completeness rule, not a free-text ban).
3. **FR05.5/5.6 — auto-confirm implied + skip-only** changes the spec (currently a boolean + manual confirm endpoint). It must go through an ADR; keep the `confirm` endpoint in the API contract unless the ADR explicitly removes it. → **Confirmed and applied** (ADR-013; `POST .../confirm` kept in §6 and tested).

---

## 4. ADR plan (SPEC-CHANGE items — create in `specs.md` Part III §10)

> **Numbering correction (verified against `specs.md` §10):** ADR-008..011 are **already taken** (Springdoc 3.x; `active` columns; TRANSFER destination side; `template_id` link). The new ADRs are therefore **ADR-012..ADR-015** (kept contiguous after ADR-011).

| ADR | Topic | Covers | Status |
| --- | --- | --- | --- |
| ADR-012 | `description` field on `TRANSACTION` (transaction only; templates may adopt later) | FR03.7 | **Created** in `specs.md` §10 |
| ADR-013 | `autoConfirm` default-on/implied + skip-only occurrence UX + `occurrenceCount` duration (quantity-first) | FR05.4, FR05.5, FR05.6 | **Created** in `specs.md` §10 |
| ADR-014 | Forecast per-account series in response (keep `points[].totalBalance`) + selectable start/end + start-date-aware initial balance | FR07.2–7.4, 4.5.1–4.5.3 | **Created** in `specs.md` §10 |
| ADR-015 | Base currency rate auto-1 (defined, never null) + deletable rates (base not deletable) | NFR05.2, NFR05.3, 4.4.1 | **Created** in `specs.md` §10 |

> No review item was classified **ALREADY-OK** in this pass: every row was either a genuine bug fixed with a regression test, a spec change taken through an ADR, or the NFR renumbering. (`DELETE /api/transactions/{id}` — which the reviewer claimed was missing — already existed and was verified, so the *claim* was wrong while the *gap* (UI button) was real: FR03.5/4.9.1 are BUG-fixed, not ALREADY-OK.)

---

**Revision:** v2 — fix session completed. Every row verified against `specs.md` + code before acting; ADR numbering corrected to ADR-012..015 (ADR-008..011 already taken); Final statuses filled with evidence; backend suite **148/0/0** green; frontend `npm run build` green; independent verification report at `docs/verification/review-fix.md`. v1 — triage generated from `review.md` + `specs.md` before the fix session.
