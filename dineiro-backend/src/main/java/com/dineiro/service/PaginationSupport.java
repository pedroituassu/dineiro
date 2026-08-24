package com.dineiro.service;

import java.util.Set;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;

/**
 * Pagination parameter handling (S2 — §6 contract conventions):
 * {@code page} 1-based (default 1), {@code size} default 20 max 100,
 * {@code sort} like {@code field,asc|desc} restricted to an allow-list.
 */
public final class PaginationSupport {

    private PaginationSupport() {
    }

    public static PageRequest pageRequest(int page, int size, String sort, Set<String> allowedFields) {
        int safePage = Math.max(page, 1) - 1;
        int safeSize = Math.min(Math.max(size, 1), 100);
        Sort sortSpec = Sort.unsorted();
        if (sort != null && !sort.isBlank()) {
            String[] parts = sort.split(",");
            String field = parts[0].trim();
            Sort.Direction dir = parts.length > 1 && parts[1].trim().equalsIgnoreCase("desc")
                    ? Sort.Direction.DESC : Sort.Direction.ASC;
            if (allowedFields.contains(field)) {
                sortSpec = Sort.by(dir, field);
            }
        }
        return PageRequest.of(safePage, safeSize, sortSpec);
    }
}
