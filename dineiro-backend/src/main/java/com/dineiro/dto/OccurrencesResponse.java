package com.dineiro.dto;

import java.time.LocalDate;
import java.util.List;

/**
 * Additive S8 endpoint — template occurrence dates within a window (powers the
 * FR07 confirm/skip simulation UI). Not part of the §6 table; documented as an
 * extension in the S8 verification report.
 */
public record OccurrencesResponse(List<LocalDate> occurrences, boolean willBeAutoConfirmed) {
}
