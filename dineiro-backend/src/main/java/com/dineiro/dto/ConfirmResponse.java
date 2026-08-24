package com.dineiro.dto;

import java.util.List;
import java.util.UUID;

/**
 * On-demand confirmation result (S5 — Domain 4.7 rule 3, endpoint 20).
 */
public record ConfirmResponse(int confirmed, List<UUID> transactionIds) {
}
