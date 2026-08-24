package com.dineiro.dto;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.UUID;

/**
 * Recurring template representation (S5 — FR05).
 */
public record RecurringTemplateResponse(
        UUID id,
        BigDecimal value,
        String type,
        LocalDate startDate,
        LocalDate endDate,
        String interval,
        boolean autoConfirm,
        boolean lastDayOfMonth,
        String currency,
        UUID sourceAccountId,
        UUID destinationAccountId,
        String sourceCustom,
        String destinationCustom,
        UUID categoryId,
        UUID counterpartyId) {
}
