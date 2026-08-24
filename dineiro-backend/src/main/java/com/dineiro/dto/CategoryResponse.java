package com.dineiro.dto;

import java.util.UUID;

/**
 * Category representation (S4 — FR04).
 */
public record CategoryResponse(UUID id, String name, String color) {
}
