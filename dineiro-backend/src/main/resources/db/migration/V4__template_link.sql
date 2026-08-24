-- S5 — link generated transactions to their template (ADR-011, Domain 4.7/4.9.4):
-- used for catch-up idempotency and series deletion.
-- SQLite cannot add FK constraints via ALTER TABLE; the column is a plain
-- reference with application-level integrity.
ALTER TABLE "transaction" ADD COLUMN template_id varchar(36);
