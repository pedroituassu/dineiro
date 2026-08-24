package com.dineiro.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.util.UUID;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.annotations.UuidGenerator;
import org.hibernate.type.SqlTypes;

/**
 * Saved external counterparty (S1 — §5 ERD; Domain 4.8; ADR-006).
 *
 * <p>Counterparty = with whom/which entity the operation happened — ALWAYS
 * external. There is NO INTERNAL/EXTERNAL type field (ADR-006): internal
 * entities are represented exclusively by ACCOUNT.</p>
 *
 * <p>{@code active} (ADR-009): logical deletion state per Domain 4.9.3 —
 * inactive counterparties disappear from the interface; FKs and the
 * free-text {@code _custom} fields keep history searchable.</p>
 */
@Entity
@Table(name = "counterparty")
public class Counterparty {

    @Id
    @UuidGenerator
    @JdbcTypeCode(SqlTypes.VARCHAR)
    @Column(length = 36)
    private UUID id;

    @Column(nullable = false)
    private String name;

    /** Logical deletion state (ADR-009, Domain 4.9.3). */
    @Column(nullable = false)
    private boolean active = true;

    protected Counterparty() {
    }

    public Counterparty(String name) {
        this.name = name;
    }

    public UUID getId() {
        return id;
    }

    public String getName() {
        return name;
    }

    public void setName(String name) {
        this.name = name;
    }

    public boolean isActive() {
        return active;
    }

    public void setActive(boolean active) {
        this.active = active;
    }
}
