package com.dineiro.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;
import java.time.LocalDate;
import java.util.UUID;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.annotations.UuidGenerator;
import org.hibernate.type.SqlTypes;

/**
 * Skipped/deleted occurrence (S1 — §5 ERD; Domain 4.9.4).
 *
 * <p>Records an occurrence that must NEVER be regenerated or confirmed —
 * not even by the Domain 4.7 startup catch-up. Unique per
 * (template, occurrenceDate) so a date can be skipped only once.</p>
 */
@Entity
@Table(name = "skipped_occurrence", uniqueConstraints = {
        @UniqueConstraint(name = "uq_skipped_occurrence_template_date", columnNames = {"template_id", "occurrence_date"})
})
public class SkippedOccurrence {

    @Id
    @UuidGenerator
    @JdbcTypeCode(SqlTypes.VARCHAR)
    @Column(length = 36)
    private UUID id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "template_id")
    private RecurringTemplate template;

    @Column(name = "occurrence_date", nullable = false)
    private LocalDate occurrenceDate;

    protected SkippedOccurrence() {
    }

    public SkippedOccurrence(RecurringTemplate template, LocalDate occurrenceDate) {
        this.template = template;
        this.occurrenceDate = occurrenceDate;
    }

    public UUID getId() {
        return id;
    }

    public RecurringTemplate getTemplate() {
        return template;
    }

    public LocalDate getOccurrenceDate() {
        return occurrenceDate;
    }
}
