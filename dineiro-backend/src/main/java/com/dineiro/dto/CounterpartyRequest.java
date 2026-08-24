package com.dineiro.dto;

import jakarta.validation.constraints.NotBlank;

/**
 * Create/update counterparty payload (S4 — FR02): name only — there is NO
 * INTERNAL/EXTERNAL type (ADR-006); every counterparty is external by
 * definition (Domain 4.8).
 */
public record CounterpartyRequest(
        @NotBlank(message = "Counterparty name is required.") String name) {
}
