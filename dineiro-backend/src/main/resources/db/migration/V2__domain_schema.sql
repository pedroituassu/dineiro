-- Dineiro domain schema (S1 — §5 ERD; Domain 4.1–4.9; ADR-002, ADR-004, ADR-006, ADR-007, ADR-009)
-- Type names mirror Hibernate 7 + SQLiteDialect exactly (ddl-auto=validate):
--   UUID ids/FKs -> varchar(36); BigDecimal -> TEXT (lossless decimals, S1 DoD);
--   boolean -> boolean; LocalDate -> date; Instant -> timestamp; String -> varchar(255).
-- "transaction" is a reserved SQLite keyword and is always quoted.

CREATE TABLE currency (
    id varchar(36) NOT NULL PRIMARY KEY,
    code varchar(255) NOT NULL,
    exchange_rate_to_base TEXT,
    updated_at timestamp NOT NULL,
    CONSTRAINT uq_currency_code UNIQUE (code)
);

CREATE TABLE app_settings (
    id varchar(36) NOT NULL PRIMARY KEY,
    base_currency varchar(255) NOT NULL,
    updated_at timestamp NOT NULL
);

CREATE TABLE category (
    id varchar(36) NOT NULL PRIMARY KEY,
    name varchar(255) NOT NULL,
    color varchar(255)
);

CREATE TABLE counterparty (
    id varchar(36) NOT NULL PRIMARY KEY,
    name varchar(255) NOT NULL,
    active boolean NOT NULL
);

CREATE TABLE account (
    id varchar(36) NOT NULL PRIMARY KEY,
    name varchar(255) NOT NULL,
    balance TEXT NOT NULL,
    initial_balance TEXT NOT NULL,
    currency_id varchar(36) NOT NULL,
    color varchar(255),
    active boolean NOT NULL,
    created_at timestamp NOT NULL,
    CONSTRAINT fk_account_currency FOREIGN KEY (currency_id) REFERENCES currency (id),
    CONSTRAINT uq_account_name UNIQUE (name)
);

CREATE TABLE "transaction" (
    id varchar(36) NOT NULL PRIMARY KEY,
    value TEXT NOT NULL,
    type varchar(255) NOT NULL CHECK (type IN ('INCOME', 'EXPENSE', 'TRANSFER')),
    date date NOT NULL,
    currency varchar(255),
    source_custom varchar(255),
    destination_custom varchar(255),
    source_account_id varchar(36),
    destination_account_id varchar(36),
    category_id varchar(36) NOT NULL,
    counterparty_id varchar(36),
    is_confirmed boolean NOT NULL,
    created_at timestamp NOT NULL,
    CONSTRAINT fk_transaction_source FOREIGN KEY (source_account_id) REFERENCES account (id),
    CONSTRAINT fk_transaction_destination FOREIGN KEY (destination_account_id) REFERENCES account (id),
    CONSTRAINT fk_transaction_category FOREIGN KEY (category_id) REFERENCES category (id),
    CONSTRAINT fk_transaction_counterparty FOREIGN KEY (counterparty_id) REFERENCES counterparty (id)
);

-- Default ordering per §6: date desc, createdAt desc
CREATE INDEX idx_transaction_default_order ON "transaction" (date DESC, created_at DESC);

CREATE TABLE recurring_template (
    id varchar(36) NOT NULL PRIMARY KEY,
    value TEXT NOT NULL,
    type varchar(255) NOT NULL CHECK (type IN ('INCOME', 'EXPENSE', 'TRANSFER')),
    start_date date NOT NULL,
    end_date date,
    interval varchar(255) NOT NULL CHECK (interval IN ('DAILY', 'WEEKLY', 'MONTHLY', 'YEARLY')),
    auto_confirm boolean NOT NULL,
    last_day_of_month boolean NOT NULL,
    currency varchar(255),
    source_custom varchar(255),
    destination_custom varchar(255),
    source_account_id varchar(36),
    destination_account_id varchar(36),
    category_id varchar(36) NOT NULL,
    counterparty_id varchar(36),
    CONSTRAINT fk_template_source FOREIGN KEY (source_account_id) REFERENCES account (id),
    CONSTRAINT fk_template_destination FOREIGN KEY (destination_account_id) REFERENCES account (id),
    CONSTRAINT fk_template_category FOREIGN KEY (category_id) REFERENCES category (id),
    CONSTRAINT fk_template_counterparty FOREIGN KEY (counterparty_id) REFERENCES counterparty (id)
);

CREATE TABLE skipped_occurrence (
    id varchar(36) NOT NULL PRIMARY KEY,
    template_id varchar(36) NOT NULL,
    occurrence_date date NOT NULL,
    CONSTRAINT fk_skipped_template FOREIGN KEY (template_id) REFERENCES recurring_template (id),
    CONSTRAINT uq_skipped_occurrence_template_date UNIQUE (template_id, occurrence_date)
);
