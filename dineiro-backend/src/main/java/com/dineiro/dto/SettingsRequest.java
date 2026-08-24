package com.dineiro.dto;

import jakarta.validation.constraints.NotBlank;

/**
 * Base currency switch payload (S2 — Domain 4.4 rule 2): the new base's rate
 * must be defined; all rates are recalculated {@code new_rate(m) = rate(m) ÷ rate(B')}.
 */
public record SettingsRequest(
        @NotBlank(message = "Base currency is required.") String baseCurrency) {
}
