package com.dineiro.controller;

import com.dineiro.dto.ConfirmRequest;
import com.dineiro.dto.ConfirmResponse;
import com.dineiro.dto.RecurringTemplateRequest;
import com.dineiro.dto.RecurringTemplateResponse;
import com.dineiro.service.RecurringTemplateService;
import jakarta.validation.Valid;
import java.net.URI;
import java.util.List;
import java.util.UUID;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Recurring templates (S5 — FR05; endpoints 16–18 and 20 per §6).
 * The scoped DELETE (endpoint 19) lands in S6 (Domain 4.9.4).
 */
@RestController
@RequestMapping("/api/recurring-templates")
public class RecurringTemplateController {

    private final RecurringTemplateService recurringTemplateService;

    public RecurringTemplateController(RecurringTemplateService recurringTemplateService) {
        this.recurringTemplateService = recurringTemplateService;
    }

    @PostMapping
    public ResponseEntity<RecurringTemplateResponse> create(
            @Valid @RequestBody RecurringTemplateRequest request) {
        RecurringTemplateResponse created = recurringTemplateService.create(request);
        return ResponseEntity.created(URI.create("/api/recurring-templates/" + created.id())).body(created);
    }

    @GetMapping
    public List<RecurringTemplateResponse> list() {
        return recurringTemplateService.list();
    }

    @PutMapping("/{id}")
    public RecurringTemplateResponse update(@PathVariable UUID id,
                                            @Valid @RequestBody RecurringTemplateRequest request) {
        return recurringTemplateService.update(id, request);
    }

    /** Domain 4.7 rule 3: on-demand confirmation of a specific or all due occurrences. */
    @PostMapping("/{id}/confirm")
    public ConfirmResponse confirm(@PathVariable UUID id,
                                   @RequestBody(required = false) ConfirmRequest request) {
        return recurringTemplateService.confirm(id,
                request == null ? null : request.occurrenceDate());
    }
}
