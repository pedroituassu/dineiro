package com.dineiro.entity;

/**
 * Transaction closed semantics (S1 — Domain 4.1, ADR-003): INCOME / EXPENSE / TRANSFER.
 */
public enum TransactionType {
    INCOME,
    EXPENSE,
    TRANSFER
}
