package com.dineiro.service;

import com.dineiro.entity.Account;
import com.dineiro.entity.TransactionType;
import com.dineiro.exception.ApiException;
import org.springframework.http.HttpStatus;

/**
 * Per-type closed-semantics validation (S3/S5 — Domain 4.1, ADR-003), shared by
 * one-off transactions and recurring templates (ADR-004: same validations).
 * Messages are the EXACT spec strings.
 */
public final class TransactionValidations {

    private TransactionValidations() {
    }

    public static void validateClosedSemantics(TransactionType type, Account source, Account destination) {
        switch (type) {
            case INCOME -> {
                if (destination == null) {
                    throw new ApiException(HttpStatus.BAD_REQUEST, "INVALID_DESTINATION_ACCOUNT",
                            "For INCOME transactions, the Destination must be an internal account.",
                            "destinationAccountId");
                }
            }
            case EXPENSE -> {
                if (source == null) {
                    throw new ApiException(HttpStatus.BAD_REQUEST, "INVALID_SOURCE_ACCOUNT",
                            "For EXPENSE transactions, the Source must be an internal account.",
                            "sourceAccountId");
                }
            }
            case TRANSFER -> {
                if (source == null || destination == null || source.getId().equals(destination.getId())) {
                    throw new ApiException(HttpStatus.BAD_REQUEST, "INVALID_TRANSFER_ACCOUNTS",
                            "For TRANSFER transactions, Source and Destination must be internal and distinct accounts.",
                            "sourceAccountId");
                }
            }
        }
    }
}
