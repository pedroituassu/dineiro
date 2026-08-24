package com.dineiro.dto;

import java.time.Instant;

/**
 * APP_SETTINGS representation (S2 — Domain 4.4): the base currency is a
 * persistent domain configuration (ADR-002).
 */
public record SettingsResponse(
        String baseCurrency,
        Instant updatedAt) {
}
