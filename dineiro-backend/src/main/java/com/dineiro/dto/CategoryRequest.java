package com.dineiro.dto;

import jakarta.validation.constraints.NotBlank;

/**
 * Create/update category payload (S4 — FR04): name + optional color.
 */
public record CategoryRequest(
        @NotBlank(message = "Category name is required.") String name,
        String color) {
}
