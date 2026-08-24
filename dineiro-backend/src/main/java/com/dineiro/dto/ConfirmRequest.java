package com.dineiro.dto;

import java.time.LocalDate;

/**
 * Optional body for on-demand confirmation (S5 — Domain 4.7 rule 3, endpoint 20):
 * {@code {"occurrenceDate": "yyyy-MM-dd"}}; absent body confirms ALL due
 * occurrences.
 */
public record ConfirmRequest(LocalDate occurrenceDate) {
}
