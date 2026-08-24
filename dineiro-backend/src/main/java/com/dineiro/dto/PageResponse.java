package com.dineiro.dto;

import java.util.List;

/**
 * Pagination envelope (S2 — §6 contract conventions):
 * {@code { "items": [...], "page": 1, "size": 20, "totalItems": 345, "totalPages": 18 }}.
 */
public record PageResponse<T>(List<T> items, int page, int size, long totalItems, int totalPages) {
}
