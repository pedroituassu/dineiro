package com.dineiro.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.annotations.UuidGenerator;
import org.hibernate.type.SqlTypes;

/**
 * Wallet / account (S1 — §5 ERD; Domain 4.2/4.3, 4.4, 4.8; ADR-007, ADR-009).
 *
 * <p>{@code balance} is a PERSISTED CACHE managed exclusively by the service
 * layer (Domain 4.3, ADR-007): balance = initial_balance + Σ confirmed
 * movements with date &lt;= today, recalculated from zero after each write.</p>
 *
 * <p>{@code active} (ADR-009): logical deletion state per Domain 4.9.2 —
 * inactive accounts disappear from lists/charts and stay out of the total
 * balance and the forecast; {@code ?includeInactive=true} restores them.</p>
 */
@Entity
@Table(name = "account")
public class Account {

    @Id
    @UuidGenerator
    @JdbcTypeCode(SqlTypes.VARCHAR)
    @Column(length = 36)
    private UUID id;

    /** Unique account name (FR01; API 409 on duplicate). */
    @Column(nullable = false, unique = true)
    private String name;

    /** Balance CACHE (Domain 4.2/4.3) — TEXT for lossless decimals in SQLite. */
    @Column(nullable = false, columnDefinition = "TEXT")
    private BigDecimal balance;

    /** Initial balance provided by the user — TEXT for lossless decimals. */
    @Column(name = "initial_balance", nullable = false, columnDefinition = "TEXT")
    private BigDecimal initialBalance;

    /** Account currency (Domain 4.4: rate belongs to CURRENCY, not the account — ADR-002). */
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "currency_id")
    private Currency currency;

    /** Optional color for charts (FR01). */
    @Column
    private String color;

    /** Logical deletion state (ADR-009, Domain 4.9.2). */
    @Column(nullable = false)
    private boolean active = true;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    protected Account() {
    }

    public Account(String name, BigDecimal initialBalance, Currency currency, String color) {
        this.name = name;
        this.initialBalance = initialBalance;
        this.balance = initialBalance; // cache starts at initial balance (KPI 03 sanity, S2)
        this.currency = currency;
        this.color = color;
        this.createdAt = Instant.now();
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

    public BigDecimal getBalance() {
        return balance;
    }

    /** Service-layer only (Domain 4.3, ADR-007): the cache is never edited by the user. */
    public void setBalance(BigDecimal balance) {
        this.balance = balance;
    }

    public BigDecimal getInitialBalance() {
        return initialBalance;
    }

    public void setInitialBalance(BigDecimal initialBalance) {
        this.initialBalance = initialBalance;
    }

    public Currency getCurrency() {
        return currency;
    }

    public void setCurrency(Currency currency) {
        this.currency = currency;
    }

    public String getColor() {
        return color;
    }

    public void setColor(String color) {
        this.color = color;
    }

    public boolean isActive() {
        return active;
    }

    public void setActive(boolean active) {
        this.active = active;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }
}
