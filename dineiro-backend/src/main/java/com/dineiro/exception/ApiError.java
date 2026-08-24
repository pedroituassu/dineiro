package com.dineiro.exception;

/**
 * Consistent API error envelope (S2 — §6 contract conventions):
 * {@code { "error": "...", "code": "MACHINE_READABLE", "field": "optional" }}.
 */
public record ApiError(String error, String code, String field) {

    public ApiError(String error, String code) {
        this(error, code, null);
    }
}
