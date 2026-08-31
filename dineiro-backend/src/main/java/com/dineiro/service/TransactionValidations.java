package com.dineiro.service;

import com.dineiro.entity.Account;
import com.dineiro.entity.TransactionType;
import com.dineiro.exception.ApiException;
import java.math.BigDecimal;
import org.springframework.http.HttpStatus;

/**
 * Per-type closed-semantics validation (S3/S5 — Domain 4.1, ADR-003), shared by
 * one-off transactions and recurring templates (ADR-004: same validations).
 * Messages are the EXACT spec strings.
 *
 * <p>Review-fix round: adds the <b>completeness rule</b> (a side is never empty —
 * wallet, counterparty or free text, never nothing) and the <b>positive-value
 * rule</b> (direction is encoded in the type, never in the sign).</p>
 */
public final class TransactionValidations {

    private TransactionValidations() {
    }

    /** Wallet-side closed semantics (Domain 4.1): exact spec messages. */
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

    /**
     * Completeness rule (Domain 4.1): every side must be filled — internal wallet,
     * saved counterparty (whose name fills the matching {@code _custom} field via
     * the filling rule) or free text — never nothing.
     */
    public static void validateCompleteness(TransactionType type, Account source, Account destination,
                                            String sourceCustom, String destinationCustom) {
        switch (type) {
            case INCOME -> {
                if (source == null && isBlank(sourceCustom)) {
                    throw new ApiException(HttpStatus.BAD_REQUEST, "SOURCE_REQUIRED",
                            "For INCOME transactions, the Source is required (wallet, counterparty or free text).",
                            "sourceCustom");
                }
            }
            case EXPENSE -> {
                if (destination == null && isBlank(destinationCustom)) {
                    throw new ApiException(HttpStatus.BAD_REQUEST, "DESTINATION_REQUIRED",
                            "For EXPENSE transactions, the Destination is required (counterparty or free text).",
                            "destinationCustom");
                }
            }
            case TRANSFER -> {
                // Both sides are internal wallets (validateClosedSemantics); no free text applies.
            }
        }
    }

    /** Value rule (Domain 4.1): value is always a positive magnitude — the type encodes direction. */
    public static void validatePositiveValue(BigDecimal value) {
        if (value == null || value.signum() <= 0) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "INVALID_VALUE",
                    "Transaction value must be a positive number.", "value");
        }
    }

    private static boolean isBlank(String s) {
        return s == null || s.isBlank();
    }
}
