package com.dineiro.dto;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

/**
 * Account representation (S2 — FR01): balance/initialBalance serialize as
 * decimal strings via the global BigDecimal serializer (§6).
 */
public record AccountResponse(
        UUID id,
        String name,
        BigDecimal balance,
        BigDecimal initialBalance,
        String currency,
        String color,
        boolean active,
        Instant createdAt) {
}
