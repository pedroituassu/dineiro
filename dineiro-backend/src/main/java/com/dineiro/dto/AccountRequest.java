package com.dineiro.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import java.math.BigDecimal;

/**
 * Create/update account payload (S2 — FR01): name (unique), initial balance,
 * currency (ISO code; implicitly created on first use — Domain 4.4 rule 5)
 * and optional color. Monetary values travel as decimal strings (§6).
 */
public record AccountRequest(
        @NotBlank(message = "Account name is required.") String name,
        @NotNull(message = "Initial balance is required.") BigDecimal initialBalance,
        @NotBlank(message = "Currency is required.") String currency,
        String color) {
}
