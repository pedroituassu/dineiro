package com.dineiro.dto;

import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;

/**
 * Audit response for GET /api/accounts/recalc (S2 — Domain 4.3 rule 7):
 * recalculates all balances from zero and reports the persisted results.
 */
public record RecalcResponse(int recalculated, List<RecalcAccount> accounts) {

    public record RecalcAccount(UUID id, String name, BigDecimal balance) {
    }
}
