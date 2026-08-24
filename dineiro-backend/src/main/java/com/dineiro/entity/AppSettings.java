package com.dineiro.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.UUID;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.annotations.UuidGenerator;
import org.hibernate.type.SqlTypes;

/**
 * Singleton application configuration (S1 — §5 ERD; Domain 4.4; ADR-002).
 *
 * <p>The base currency is a PERSISTENT domain configuration — not ephemeral
 * front-end state. Exactly one row is enforced by the service layer (S2).</p>
 */
@Entity
@Table(name = "app_settings")
public class AppSettings {

    @Id
    @UuidGenerator
    @JdbcTypeCode(SqlTypes.VARCHAR)
    @Column(length = 36)
    private UUID id;

    /** Base currency for consolidation (e.g., BRL). */
    @Column(name = "base_currency", nullable = false)
    private String baseCurrency;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    protected AppSettings() {
    }

    public AppSettings(String baseCurrency) {
        this.baseCurrency = baseCurrency;
        this.updatedAt = Instant.now();
    }

    public UUID getId() {
        return id;
    }

    public String getBaseCurrency() {
        return baseCurrency;
    }

    public void setBaseCurrency(String baseCurrency) {
        this.baseCurrency = baseCurrency;
        this.updatedAt = Instant.now();
    }

    public Instant getUpdatedAt() {
        return updatedAt;
    }
}
