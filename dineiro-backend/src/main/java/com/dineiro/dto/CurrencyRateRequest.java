package com.dineiro.dto;

import jakarta.validation.constraints.NotNull;
import java.math.BigDecimal;

/**
 * Update exchange rate payload (S2 — Domain 4.4): the rate belongs to the
 * currency and is relative to the current base currency (ADR-002).
 * Serialized as a decimal string (§6); malformed values → 400.
 */
public record CurrencyRateRequest(
        @NotNull(message = "Exchange rate is required.") BigDecimal exchangeRateToBase) {
}
