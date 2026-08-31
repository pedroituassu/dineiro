-- Review-fix round (ADR-012, ADR-013):
--   1. TRANSACTION.description — optional free text (ADR-012, FR03.7).
--   2. RECURRING_TEMPLATE.occurrence_count — optional quantity of occurrences
--      (quantity-first duration, e.g. "12 months" = MONTHLY + 12; ADR-013/FR05.4).
--      When both occurrence_count and end_date are set, the limit that comes
--      first applies (Domain 4.6 rule 3).
-- SQLite: plain ADD COLUMN (no ALTER TABLE constraints), same pattern as V3/V4.
ALTER TABLE "transaction" ADD COLUMN description varchar(255);
ALTER TABLE recurring_template ADD COLUMN occurrence_count INTEGER;
