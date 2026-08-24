package com.dineiro.dto;

import jakarta.validation.constraints.NotNull;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.UUID;

/**
 * Create/update recurring template payload (S5 — FR05; Domain 4.6; ADR-004).
 * The template is a "mold" of a transaction: same source/destination structure
 * and the SAME per-type validations (INCOME → internal destination; EXPENSE →
 * internal source; TRANSFER → both, distinct). {@code endDate} is optional and
 * EXCLUSIVE; {@code lastDayOfMonth} applies to MONTHLY only.
 */
public record RecurringTemplateRequest(
        @NotNull(message = "Value is required.") BigDecimal value,
        @NotNull(message = "Type is required.") TransactionTypeDto type,
        @NotNull(message = "Start date is required.") LocalDate startDate,
        LocalDate endDate,
        @NotNull(message = "Interval is required.") RecurrenceIntervalDto interval,
        Boolean autoConfirm,
        Boolean lastDayOfMonth,
        String currency,
        UUID sourceAccountId,
        UUID destinationAccountId,
        @NotNull(message = "Category is required.") UUID categoryId,
        UUID counterpartyId,
        String sourceCustom,
        String destinationCustom) {

    public enum TransactionTypeDto {
        INCOME, EXPENSE, TRANSFER
    }

    public enum RecurrenceIntervalDto {
        DAILY, WEEKLY, MONTHLY, YEARLY
    }
}
