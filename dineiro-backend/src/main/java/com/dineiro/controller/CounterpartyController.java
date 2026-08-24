package com.dineiro.controller;

import com.dineiro.dto.CounterpartyRequest;
import com.dineiro.dto.CounterpartyResponse;
import com.dineiro.service.CounterpartyService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import jakarta.validation.Valid;
import java.net.URI;
import java.util.List;
import java.util.UUID;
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
 * Counterparties (S4 — FR02; endpoints 9–11 per §6; delete modes in S6 —
 * Domain 4.9.3).
 */
@RestController
@RequestMapping("/api/counterparties")
public class CounterpartyController {

    private final CounterpartyService counterpartyService;

    public CounterpartyController(CounterpartyService counterpartyService) {
        this.counterpartyService = counterpartyService;
    }

    @PostMapping
    @Operation(summary = "Create a counterparty (no INTERNAL/EXTERNAL type — ADR-006)")
    @ApiResponses({
            @ApiResponse(responseCode = "201", description = "Created"),
            @ApiResponse(responseCode = "400", description = "Validation error"),
            @ApiResponse(responseCode = "409", description = "Duplicate name")
    })
    public ResponseEntity<CounterpartyResponse> create(@Valid @RequestBody CounterpartyRequest request) {
        CounterpartyResponse created = counterpartyService.create(request);
        return ResponseEntity.created(URI.create("/api/counterparties/" + created.id())).body(created);
    }

    @GetMapping
    @Operation(summary = "List counterparties (?includeInactive=true for inactive ones)")
    @ApiResponses(@ApiResponse(responseCode = "200", description = "Counterparties"))
    public List<CounterpartyResponse> list(@RequestParam(defaultValue = "false") boolean includeInactive) {
        return counterpartyService.list(includeInactive);
    }

    @PutMapping("/{id}")
    @Operation(summary = "Update a counterparty")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Updated"),
            @ApiResponse(responseCode = "404", description = "Not found"),
            @ApiResponse(responseCode = "409", description = "Duplicate name")
    })
    public CounterpartyResponse update(@PathVariable UUID id, @Valid @RequestBody CounterpartyRequest request) {
        return counterpartyService.update(id, request);
    }

    /** Domain 4.9.3 (S6): mode=logical|physical required when the counterparty is in use. */
    @DeleteMapping("/{id}")
    @Operation(summary = "Delete a counterparty (mode=logical|physical required when in use)")
    @ApiResponses({
            @ApiResponse(responseCode = "204", description = "Deleted"),
            @ApiResponse(responseCode = "400", description = "mode required or invalid"),
            @ApiResponse(responseCode = "404", description = "Not found")
    })
    public ResponseEntity<Void> delete(@PathVariable UUID id,
                                       @RequestParam(required = false) String mode) {
        counterpartyService.delete(id, mode);
        return ResponseEntity.noContent().build();
    }
}
