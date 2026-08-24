-- Dineiro Flyway baseline (S0 — §8.3, KPI 04): establishes the migration history.
-- The domain schema is introduced by S1 (IMPLEMENTATION-PLAN.md S1) via V2+.
-- This marker table has no domain meaning and is never referenced by the domain model.
CREATE TABLE IF NOT EXISTS app_meta (
    id INTEGER PRIMARY KEY CHECK (id = 1),
    created_at TEXT NOT NULL DEFAULT (datetime('now'))
);

INSERT OR IGNORE INTO app_meta (id) VALUES (1);
