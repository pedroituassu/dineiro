-- S7 — Idempotency-Key support (specs.md §6 contract conventions, audited in S7):
-- resending the same Idempotency-Key on a POST returns the already-created
-- resource (200) without duplicating. The stored response is replayed verbatim.
CREATE TABLE idempotency_record (
    id varchar(36) NOT NULL PRIMARY KEY,
    idempotency_key varchar(255) NOT NULL,
    path varchar(255) NOT NULL,
    status_code integer NOT NULL,
    response_body TEXT NOT NULL,
    created_at timestamp NOT NULL,
    CONSTRAINT uq_idempotency_key_path UNIQUE (idempotency_key, path)
);
