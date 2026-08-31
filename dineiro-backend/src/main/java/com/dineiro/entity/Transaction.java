package com.dineiro.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.annotations.UuidGenerator;
import org.hibernate.type.SqlTypes;

/**
 * One-off transaction (S1 — §5 ERD; Domain 4.1, 4.2; ADR-003, ADR-007).
 *
 * <p>Closed semantics per type (Domain 4.1): INCOME → internal destination;
 * EXPENSE → internal source; TRANSFER → both internal and distinct. The
 * {@code _custom} free text is ALWAYS populated (even with a saved
 * counterparty), keeping free-text search working after counterparty
 * deletion. {@code currency} is the ISO code (optional; inherits the source
 * wallet's currency). {@code isConfirmed}: only confirmed transactions with
 * date &lt;= today affect balances (Domain 4.2/4.3).</p>
 *
 * <p>The physical table is quoted because {@code transaction} is a reserved
 * keyword in SQLite; Hibernate quotes the identifier in all generated SQL.</p>
 */
@Entity
@Table(name = "`transaction`")
public class Transaction {

    @Id
    @UuidGenerator
    @JdbcTypeCode(SqlTypes.VARCHAR)
    @Column(length = 36)
    private UUID id;

    /** Monetary value — TEXT for lossless decimals in SQLite. */
    @Column(nullable = false, columnDefinition = "TEXT")
    private BigDecimal value;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private TransactionType type;

    /** Any past or future date (Domain 4.1). */
    @Column(nullable = false)
    private LocalDate date;

    /** Optional free-text annotation (ADR-012, FR03.7) — e.g. "August electricity bill". */
    @Column
    private String description;

    /** ISO code; null → inherits the source wallet's currency (Domain 4.1). */
    @Column
    private String currency;

    /**
     * Destination side of a TRANSFER (ADR-010): {@code destination_value =
     * value × rate(source) ÷ rate(destination)} in the destination account's
     * currency. Same-currency transfers store {@code value}. INCOME/EXPENSE
     * keep it null — the balance formula then uses {@code value} directly.
     * Persisted so the from-zero recalculation (Domain 4.3) is deterministic
     * and independent of later rate changes (KPI 03).
     */
    @Column(name = "destination_value", columnDefinition = "TEXT")
    private BigDecimal destinationValue;

    /** Destination account's currency code (ADR-010); null for INCOME/EXPENSE. */
    @Column(name = "destination_currency")
    private String destinationCurrency;

    @Column(name = "source_custom")
    private String sourceCustom;

    @Column(name = "destination_custom")
    private String destinationCustom;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "source_account_id")
    private Account sourceAccount;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "destination_account_id")
    private Account destinationAccount;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "category_id")
    private Category category;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "counterparty_id")
    private Counterparty counterparty;

    /**
     * Link to the recurring template that generated this transaction (ADR-011):
     * set by the Domain 4.7 catch-up and the on-demand confirm endpoint. Used for
     * catch-up idempotency ("already-confirmed occurrences are not recreated")
     * and Domain 4.9.4 series deletion. Null for manual transactions.
     */
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "template_id")
    private RecurringTemplate template;

    /** Confirmation state (Domain 4.2/4.3): only confirmed enters balances. */
    @Column(name = "is_confirmed", nullable = false)
    private boolean isConfirmed = true;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    protected Transaction() {
    }

    public Transaction(BigDecimal value, TransactionType type, LocalDate date, String currency,
                       String sourceCustom, String destinationCustom,
                       Account sourceAccount, Account destinationAccount,
                       Category category, Counterparty counterparty, boolean isConfirmed) {
        this(value, type, date, null, currency, sourceCustom, destinationCustom,
                sourceAccount, destinationAccount, category, counterparty, isConfirmed);
    }

    public Transaction(BigDecimal value, TransactionType type, LocalDate date, String description, String currency,
                       String sourceCustom, String destinationCustom,
                       Account sourceAccount, Account destinationAccount,
                       Category category, Counterparty counterparty, boolean isConfirmed) {
        this.value = value;
        this.type = type;
        this.date = date;
        this.description = description;
        this.currency = currency;
        this.sourceCustom = sourceCustom;
        this.destinationCustom = destinationCustom;
        this.sourceAccount = sourceAccount;
        this.destinationAccount = destinationAccount;
        this.category = category;
        this.counterparty = counterparty;
        this.isConfirmed = isConfirmed;
        this.createdAt = Instant.now();
    }

    public UUID getId() {
        return id;
    }

    public BigDecimal getValue() {
        return value;
    }

    public void setValue(BigDecimal value) {
        this.value = value;
    }

    public TransactionType getType() {
        return type;
    }

    public void setType(TransactionType type) {
        this.type = type;
    }

    public LocalDate getDate() {
        return date;
    }

    public void setDate(LocalDate date) {
        this.date = date;
    }

    public String getDescription() {
        return description;
    }

    public void setDescription(String description) {
        this.description = description;
    }

    public String getCurrency() {
        return currency;
    }

    public void setCurrency(String currency) {
        this.currency = currency;
    }

    public BigDecimal getDestinationValue() {
        return destinationValue;
    }

    public void setDestinationValue(BigDecimal destinationValue) {
        this.destinationValue = destinationValue;
    }

    public String getDestinationCurrency() {
        return destinationCurrency;
    }

    public void setDestinationCurrency(String destinationCurrency) {
        this.destinationCurrency = destinationCurrency;
    }

    public String getSourceCustom() {
        return sourceCustom;
    }

    public void setSourceCustom(String sourceCustom) {
        this.sourceCustom = sourceCustom;
    }

    public String getDestinationCustom() {
        return destinationCustom;
    }

    public void setDestinationCustom(String destinationCustom) {
        this.destinationCustom = destinationCustom;
    }

    public Account getSourceAccount() {
        return sourceAccount;
    }

    public void setSourceAccount(Account sourceAccount) {
        this.sourceAccount = sourceAccount;
    }

    public Account getDestinationAccount() {
        return destinationAccount;
    }

    public void setDestinationAccount(Account destinationAccount) {
        this.destinationAccount = destinationAccount;
    }

    public Category getCategory() {
        return category;
    }

    public void setCategory(Category category) {
        this.category = category;
    }

    public Counterparty getCounterparty() {
        return counterparty;
    }

    public void setCounterparty(Counterparty counterparty) {
        this.counterparty = counterparty;
    }

    public RecurringTemplate getTemplate() {
        return template;
    }

    public void setTemplate(RecurringTemplate template) {
        this.template = template;
    }

    public boolean isConfirmed() {
        return isConfirmed;
    }

    public void setConfirmed(boolean confirmed) {
        isConfirmed = confirmed;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }
}
