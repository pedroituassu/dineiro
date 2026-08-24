package com.dineiro.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.annotations.UuidGenerator;
import org.hibernate.type.SqlTypes;

/**
 * Currency catalog (S1 — §5 ERD; Domain 4.4; ADR-002).
 *
 * <p>{@code exchangeRateToBase} is relative to the CURRENT base currency
 * (APP_SETTINGS.baseCurrency) and may be null until the user defines it.
 * The rate belongs to the currency, never to the account (ADR-002).</p>
 */
@Entity
@Table(name = "currency")
public class Currency {

    @Id
    @UuidGenerator
    @JdbcTypeCode(SqlTypes.VARCHAR)
    @Column(length = 36)
    private UUID id;

    /** ISO 4217 code (e.g., BRL, USD, EUR) — unique. */
    @Column(nullable = false, unique = true)
    private String code;

    /**
     * Rate relative to the current base currency; may be null.
     * Stored as TEXT in SQLite for lossless decimal round-trips (S1 DoD).
     */
    @Column(name = "exchange_rate_to_base", columnDefinition = "TEXT")
    private BigDecimal exchangeRateToBase;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    protected Currency() {
    }

    public Currency(String code) {
        this.code = code;
        this.updatedAt = Instant.now();
    }

    public UUID getId() {
        return id;
    }

    public String getCode() {
        return code;
    }

    public BigDecimal getExchangeRateToBase() {
        return exchangeRateToBase;
    }

    public void setExchangeRateToBase(BigDecimal exchangeRateToBase) {
        this.exchangeRateToBase = exchangeRateToBase;
        this.updatedAt = Instant.now();
    }

    public Instant getUpdatedAt() {
        return updatedAt;
    }
}
