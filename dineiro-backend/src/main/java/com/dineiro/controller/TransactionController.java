package com.dineiro.controller;

import com.dineiro.dto.PageResponse;
import com.dineiro.dto.TransactionRequest;
import com.dineiro.dto.TransactionResponse;
import com.dineiro.service.PaginationSupport;
import com.dineiro.service.TransactionService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import jakarta.validation.Valid;
import java.net.URI;
import java.time.LocalDate;
import java.util.Set;
import java.util.UUID;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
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
 * One-off transactions (S3 — FR03, FR06; endpoints 12–15 per §6).
 * Default ordering: date desc, createdAt desc (spec §6).
 */
@RestController
@RequestMapping("/api/transactions")
public class TransactionController {

    private static final Set<String> SORTABLE = Set.of("date", "createdAt");

    private final TransactionService transactionService;

    public TransactionController(TransactionService transactionService) {
        this.transactionService = transactionService;
    }

    @PostMapping
    @Operation(summary = "Create a one-off transaction (closed semantics per type, Domain 4.1)")
    @ApiResponses({
            @ApiResponse(responseCode = "201", description = "Created (TRANSFER exposes destinationValue/destinationCurrency)"),
            @ApiResponse(responseCode = "400", description = "Per-type validation or missing exchange rate for a transfer"),
            @ApiResponse(responseCode = "404", description = "Missing account/category/counterparty")
    })
    public ResponseEntity<TransactionResponse> create(@Valid @RequestBody TransactionRequest request) {
        TransactionResponse created = transactionService.create(request);
        return ResponseEntity.created(URI.create("/api/transactions/" + created.id())).body(created);
    }

    @GetMapping
    @Operation(summary = "List transactions with pagination and filters (FR06)")
    @ApiResponses(@ApiResponse(responseCode = "200", description = "Paginated transactions"))
    public PageResponse<TransactionResponse> list(
            @RequestParam(defaultValue = "1") int page,
            @RequestParam(defaultValue = "20") int size,
            @RequestParam(defaultValue = "date,desc") String sort,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate dateFrom,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate dateTo,
            @RequestParam(required = false) UUID categoryId,
            @RequestParam(required = false) UUID accountId,
            @RequestParam(required = false) UUID counterpartyId,
            @RequestParam(required = false) UUID templateId,
            @RequestParam(required = false) String q) {
        PageRequest base = PaginationSupport.pageRequest(page, size, sort, SORTABLE);
        // Default ordering: date desc, createdAt desc (§6); createdAt always the tie-breaker
        Sort effective = base.getSort().isSorted() ? base.getSort()
                : Sort.by(Sort.Direction.DESC, "date");
        if (effective.getOrderFor("createdAt") == null) {
            effective = effective.and(Sort.by(Sort.Direction.DESC, "createdAt"));
        }
        PageRequest pageable = PageRequest.of(base.getPageNumber(), base.getPageSize(), effective);
        return transactionService.list(dateFrom, dateTo, categoryId, accountId, counterpartyId,
                templateId, q, pageable);
    }

    @GetMapping("/{id}")
    @Operation(summary = "Get a transaction")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Transaction"),
            @ApiResponse(responseCode = "404", description = "Not found")
    })
    public TransactionResponse get(@PathVariable UUID id) {
        return transactionService.get(id);
    }

    @PutMapping("/{id}")
    @Operation(summary = "Update a transaction (recalculates the union of affected accounts)")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Updated"),
            @ApiResponse(responseCode = "400", description = "Validation"),
            @ApiResponse(responseCode = "404", description = "Not found")
    })
    public TransactionResponse update(@PathVariable UUID id, @Valid @RequestBody TransactionRequest request) {
        return transactionService.update(id, request);
    }

    @DeleteMapping("/{id}")
    @Operation(summary = "Delete a transaction (recalculates affected accounts)")
    @ApiResponses({
            @ApiResponse(responseCode = "204", description = "Deleted"),
            @ApiResponse(responseCode = "404", description = "Not found")
    })
    public ResponseEntity<Void> delete(@PathVariable UUID id) {
        transactionService.delete(id);
        return ResponseEntity.noContent().build();
    }
}
