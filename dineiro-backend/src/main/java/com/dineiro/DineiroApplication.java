package com.dineiro;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;

/**
 * Dineiro back-end entry point (S0 — §8.1, §8.4).
 *
 * <p>Local single-user MVP: source of truth is the local SQLite database accessed
 * through this API (ADR-001, NFR06); the front-end always talks to the API.</p>
 */
@SpringBootApplication
public class DineiroApplication {

    public static void main(String[] args) {
        SpringApplication.run(DineiroApplication.class, args);
    }
}
