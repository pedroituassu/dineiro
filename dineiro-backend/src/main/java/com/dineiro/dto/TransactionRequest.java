package com.dineiro.dto;

import jakarta.validation.constraints.NotNull;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.UUID;

/**
 * Create/update one-off transaction payload (S3 — FR03; Domain 4.1).
 *
 * <p>Closed semantics per type: INCOME → {@code destinationAccountId} required
 * (internal); EXPENSE → {@code sourceAccountId} required (internal); TRANSFER →
 * both required, internal and distinct. Completeness: every side (source and
 * destination) must be filled — wallet, counterparty or free text, never empty.
 * {@code value} must be a positive magnitude (the type encodes direction).
 * {@code currency} optional — inherits the source wallet (destination for
 * INCOME); in TRANSFER the value is always expressed in the source account's
 * currency. {@code description} optional free text (ADR-012).
 * {@code sourceCustom}/{@code destinationCustom} free text; a saved counterparty
 * populates BOTH its FK and the matching free-text field (filling rule).</p>
 */
public record TransactionRequest(
        @NotNull(message = "Transaction type is required.") TransactionTypeDto type,
        @NotNull(message = "Value is required.") BigDecimal value,
        String currency,
        @NotNull(message = "Date is required.") LocalDate date,
        @NotNull(message = "Category is required.") UUID categoryId,
        UUID counterpartyId,
        UUID sourceAccountId,
        UUID destinationAccountId,
        String sourceCustom,
        String destinationCustom,
        String description) {

    public enum TransactionTypeDto {
        INCOME, EXPENSE, TRANSFER
    }
}
