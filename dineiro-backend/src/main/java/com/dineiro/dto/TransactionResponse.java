package com.dineiro.dto;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

/**
 * Transaction representation (S3 — §6 example): value/balance as decimal
 * strings; TRANSFER exposes destinationValue/destinationCurrency (ADR-010);
 * description is the optional annotation field (ADR-012).
 */
public record TransactionResponse(
        UUID id,
        String type,
        BigDecimal value,
        String currency,
        BigDecimal destinationValue,
        String destinationCurrency,
        LocalDate date,
        UUID sourceAccountId,
        UUID destinationAccountId,
        String sourceCustom,
        String destinationCustom,
        UUID categoryId,
        UUID counterpartyId,
        boolean isConfirmed,
        Instant createdAt,
        String description) {
}
