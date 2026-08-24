package com.dineiro.dto;

import java.util.UUID;

/**
 * Counterparty representation (S4 — FR02, ADR-006): id, name and logical
 * deletion state (ADR-009). No INTERNAL/EXTERNAL type field.
 */
public record CounterpartyResponse(UUID id, String name, boolean active) {
}
