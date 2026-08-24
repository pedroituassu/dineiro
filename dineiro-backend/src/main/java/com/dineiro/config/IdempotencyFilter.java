package com.dineiro.config;

import com.dineiro.entity.IdempotencyRecord;
import com.dineiro.repository.IdempotencyRecordRepository;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;
import org.springframework.web.util.ContentCachingResponseWrapper;

/**
 * Idempotency-Key support (S7 — §6 contract conventions): a POST carrying an
 * {@code Idempotency-Key} (UUID) header — the FIRST successful response
 * (2xx) is stored per (key, path); resending the same key returns the stored
 * response (200) WITHOUT duplicating the resource. Single-user MVP: no race
 * between concurrent writers (Domain 4.3 rule 6).
 */
@Component
@Order(Ordered.HIGHEST_PRECEDENCE + 10)
public class IdempotencyFilter extends OncePerRequestFilter {

    private final IdempotencyRecordRepository idempotencyRecordRepository;

    public IdempotencyFilter(IdempotencyRecordRepository idempotencyRecordRepository) {
        this.idempotencyRecordRepository = idempotencyRecordRepository;
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response,
                                    FilterChain chain) throws ServletException, IOException {
        String key = request.getHeader("Idempotency-Key");
        boolean isPost = "POST".equalsIgnoreCase(request.getMethod());
        if (!isPost || key == null || key.isBlank()) {
            chain.doFilter(request, response);
            return;
        }
        String path = request.getRequestURI();
        var existing = idempotencyRecordRepository.findByIdempotencyKeyAndPath(key, path);
        if (existing.isPresent()) {
            replay(existing.get(), response);
            return;
        }
        ContentCachingResponseWrapper wrapper = new ContentCachingResponseWrapper(response);
        chain.doFilter(request, wrapper);
        if (wrapper.getStatus() >= 200 && wrapper.getStatus() < 300) {
            idempotencyRecordRepository.save(new IdempotencyRecord(
                    key, path, wrapper.getStatus(),
                    new String(wrapper.getContentAsByteArray(), StandardCharsets.UTF_8)));
        }
        wrapper.copyBodyToResponse();
    }

    private void replay(IdempotencyRecord record, HttpServletResponse response) throws IOException {
        response.setStatus(200); // resend → already-created resource as 200 (§6)
        response.setContentType("application/json");
        response.setCharacterEncoding(StandardCharsets.UTF_8.name());
        response.getWriter().write(record.getResponseBody());
    }
}
