package com.dineiro.dto;

import java.math.BigDecimal;
import java.time.Instant;

/**
 * Currency representation (S2 — Domain 4.4). {@code exchangeRateToBase} is
 * relative to the current base currency and may be null (yellow alert, 1:1
 * fallback in the forecast — Domain 4.5; 400 on transfers — Domain 4.1).
 */
public record CurrencyResponse(
        String code,
        BigDecimal exchangeRateToBase,
        Instant updatedAt) {
}
