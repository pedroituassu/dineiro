-- S3 — persist the destination side of TRANSFER (ADR-010, Domain 4.1/4.2/4.3, KPI 03):
-- destination_value (decimal, TEXT for lossless storage) + destination_currency (ISO code).
-- The from-zero balance recalculation uses the stored destination side, so it stays
-- deterministic even when exchange rates change later (base switches, Domain 4.4 rule 2).
ALTER TABLE "transaction" ADD COLUMN destination_value TEXT;
ALTER TABLE "transaction" ADD COLUMN destination_currency varchar(255);
