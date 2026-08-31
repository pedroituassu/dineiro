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
import java.time.LocalDate;
import java.util.UUID;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.annotations.UuidGenerator;
import org.hibernate.type.SqlTypes;

/**
 * Recurring transaction template (S1 — §5 ERD; Domain 4.6; ADR-004).
 *
 * <p>The template is a "mold" of a transaction (ADR-004): it uses the SAME
 * source/destination structure as TRANSACTION (sourceAccountId,
 * destinationAccountId, sourceCustom, destinationCustom, counterpartyId,
 * currency) with the SAME per-type validations. Generated instances inherit
 * all these fields. {@code currency} is the ISO code (optional).</p>
 */
@Entity
@Table(name = "recurring_template")
public class RecurringTemplate {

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

    @Column(name = "start_date", nullable = false)
    private LocalDate startDate;

    /** Optional; occurrences on/after it are not generated (Domain 4.6 rule 3). */
    @Column(name = "end_date")
    private LocalDate endDate;

    /**
     * Optional quantity of occurrences (ADR-013, FR05.4): "12 months" = MONTHLY
     * + 12. When both {@code occurrenceCount} and {@code endDate} are set, the
     * limit that comes first applies (Domain 4.6 rule 3).
     */
    @Column(name = "occurrence_count")
    private Integer occurrenceCount;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private RecurrenceInterval interval;

    /**
     * Automatic confirmation by startup catch-up (Domain 4.7, ADR-005).
     * Defaults to TRUE — automatic confirmation is the implied behavior
     * (ADR-013): the UI offers no checkbox and no manual confirm action.
     */
    @Column(name = "auto_confirm", nullable = false)
    private boolean autoConfirm = true;

    /** MONTHLY occurrences always on the last day of the month (Domain 4.6). */
    @Column(name = "last_day_of_month", nullable = false)
    private boolean lastDayOfMonth = false;

    /** ISO code; optional — inherits the source wallet's currency. */
    @Column
    private String currency;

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

    protected RecurringTemplate() {
    }

    public RecurringTemplate(BigDecimal value, TransactionType type, LocalDate startDate, LocalDate endDate,
                             RecurrenceInterval interval, boolean autoConfirm, boolean lastDayOfMonth,
                             String currency, String sourceCustom, String destinationCustom,
                             Account sourceAccount, Account destinationAccount,
                             Category category, Counterparty counterparty) {
        this(value, type, startDate, endDate, null, interval, autoConfirm, lastDayOfMonth,
                currency, sourceCustom, destinationCustom, sourceAccount, destinationAccount,
                category, counterparty);
    }

    public RecurringTemplate(BigDecimal value, TransactionType type, LocalDate startDate, LocalDate endDate,
                             Integer occurrenceCount, RecurrenceInterval interval, boolean autoConfirm,
                             boolean lastDayOfMonth, String currency, String sourceCustom,
                             String destinationCustom, Account sourceAccount, Account destinationAccount,
                             Category category, Counterparty counterparty) {
        this.value = value;
        this.type = type;
        this.startDate = startDate;
        this.endDate = endDate;
        this.occurrenceCount = occurrenceCount;
        this.interval = interval;
        this.autoConfirm = autoConfirm;
        this.lastDayOfMonth = lastDayOfMonth;
        this.currency = currency;
        this.sourceCustom = sourceCustom;
        this.destinationCustom = destinationCustom;
        this.sourceAccount = sourceAccount;
        this.destinationAccount = destinationAccount;
        this.category = category;
        this.counterparty = counterparty;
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

    public LocalDate getStartDate() {
        return startDate;
    }

    public void setStartDate(LocalDate startDate) {
        this.startDate = startDate;
    }

    public LocalDate getEndDate() {
        return endDate;
    }

    public void setEndDate(LocalDate endDate) {
        this.endDate = endDate;
    }

    public Integer getOccurrenceCount() {
        return occurrenceCount;
    }

    public void setOccurrenceCount(Integer occurrenceCount) {
        this.occurrenceCount = occurrenceCount;
    }

    public RecurrenceInterval getInterval() {
        return interval;
    }

    public void setInterval(RecurrenceInterval interval) {
        this.interval = interval;
    }

    public boolean isAutoConfirm() {
        return autoConfirm;
    }

    public void setAutoConfirm(boolean autoConfirm) {
        this.autoConfirm = autoConfirm;
    }

    public boolean isLastDayOfMonth() {
        return lastDayOfMonth;
    }

    public void setLastDayOfMonth(boolean lastDayOfMonth) {
        this.lastDayOfMonth = lastDayOfMonth;
    }

    public String getCurrency() {
        return currency;
    }

    public void setCurrency(String currency) {
        this.currency = currency;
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
}
