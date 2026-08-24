package com.dineiro.config;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

/**
 * Security toggle filter (S0 — §8.5, FR08).
 *
 * <p>Honors {@code app.security.enabled}:</p>
 * <ul>
 *   <li>{@code false} (local profile): every route is allowed, no token required
 *       (local single-user MVP, no login screen).</li>
 *   <li>{@code true} (prod profile): every route requires an
 *       {@code Authorization: Bearer <token>} header. In the MVP the signature
 *       validation is a stub — any non-blank token is accepted.</li>
 * </ul>
 */
@Component
@Order(Ordered.HIGHEST_PRECEDENCE)
public class LocalSecurityFilter extends OncePerRequestFilter {

    private final boolean securityEnabled;

    public LocalSecurityFilter(@Value("${app.security.enabled:false}") boolean securityEnabled) {
        this.securityEnabled = securityEnabled;
    }

    @Override
    protected boolean shouldNotFilter(HttpServletRequest request) {
        return !securityEnabled;
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        String header = request.getHeader("Authorization");
        boolean authorized = header != null
                && header.startsWith("Bearer ")
                && !header.substring("Bearer ".length()).isBlank();
        if (!authorized) {
            response.setStatus(HttpServletResponse.SC_UNAUTHORIZED);
            response.setContentType("application/json");
            response.setCharacterEncoding(StandardCharsets.UTF_8.name());
            response.getWriter().write("""
                    {"error":"Missing or invalid Authorization token.","code":"UNAUTHORIZED"}""");
            return;
        }
        chain.doFilter(request, response);
    }
}
