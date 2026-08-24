package com.dineiro.controller;

import com.dineiro.dto.ConfirmRequest;
import com.dineiro.dto.ConfirmResponse;
import com.dineiro.dto.RecurringTemplateRequest;
import com.dineiro.dto.RecurringTemplateResponse;
import com.dineiro.service.RecurringTemplateService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import jakarta.validation.Valid;
import java.net.URI;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * Recurring templates (S5 — FR05; endpoints 16–18, 20–21 per §6).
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
    @Operation(summary = "Create a recurring template (transaction-mold structure, ADR-004)")
    @ApiResponses({
            @ApiResponse(responseCode = "201", description = "Created"),
            @ApiResponse(responseCode = "400", description = "Validation"),
            @ApiResponse(responseCode = "404", description = "Missing account/category/counterparty")
    })
    public ResponseEntity<RecurringTemplateResponse> create(
            @Valid @RequestBody RecurringTemplateRequest request) {
        RecurringTemplateResponse created = recurringTemplateService.create(request);
        return ResponseEntity.created(URI.create("/api/recurring-templates/" + created.id())).body(created);
    }

    @GetMapping
    @Operation(summary = "List recurring templates")
    @ApiResponses(@ApiResponse(responseCode = "200", description = "Templates"))
    public List<RecurringTemplateResponse> list() {
        return recurringTemplateService.list();
    }

    /** Additive S8: occurrence dates for the FR07 confirm/skip simulation UI. */
    @GetMapping("/{id}/occurrences")
    @Operation(summary = "Occurrence dates of a template within a window (additive S8 extension)")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Occurrence dates"),
            @ApiResponse(responseCode = "404", description = "Not found")
    })
    public com.dineiro.dto.OccurrencesResponse occurrences(
            @PathVariable UUID id,
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate startDate,
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate endDate) {
        return recurringTemplateService.occurrences(id, startDate, endDate);
    }

    @PutMapping("/{id}")
    @Operation(summary = "Update a recurring template")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Updated"),
            @ApiResponse(responseCode = "400", description = "Validation"),
            @ApiResponse(responseCode = "404", description = "Not found")
    })
    public RecurringTemplateResponse update(@PathVariable UUID id,
                                            @Valid @RequestBody RecurringTemplateRequest request) {
        return recurringTemplateService.update(id, request);
    }

    /** Domain 4.7 rule 3: on-demand confirmation of a specific or all due occurrences. */
    @PostMapping("/{id}/confirm")
    @Operation(summary = "Confirm occurrences on demand (specific date or all due)")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Confirmed"),
            @ApiResponse(responseCode = "400", description = "Invalid or skipped occurrence"),
            @ApiResponse(responseCode = "404", description = "Not found")
    })
    public ConfirmResponse confirm(@PathVariable UUID id,
                                   @RequestBody(required = false) ConfirmRequest request) {
        return recurringTemplateService.confirm(id,
                request == null ? null : request.occurrenceDate());
    }

    /**
     * Domain 4.9.4 (S6): scoped deletion — scope=occurrence|series-from|all, with
     * the date query param for occurrence/series-from. Always physical; never silent.
     */
    @DeleteMapping("/{id}")
    @Operation(summary = "Delete occurrences with a scope (occurrence|series-from|all)")
    @ApiResponses({
            @ApiResponse(responseCode = "204", description = "Deleted"),
            @ApiResponse(responseCode = "400", description = "scope/date required or invalid"),
            @ApiResponse(responseCode = "404", description = "Not found")
    })
    public ResponseEntity<Void> delete(@PathVariable UUID id,
                                       @RequestParam(required = false) String scope,
                                       @RequestParam(required = false)
                                       @DateTimeFormat(iso = DateTimeFormat.ISO.DATE)
                                       LocalDate date) {
        recurringTemplateService.delete(id, scope, date);
        return ResponseEntity.noContent().build();
    }
}
