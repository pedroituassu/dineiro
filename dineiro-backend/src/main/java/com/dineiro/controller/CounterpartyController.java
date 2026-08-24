package com.dineiro.controller;

import com.dineiro.dto.CounterpartyRequest;
import com.dineiro.dto.CounterpartyResponse;
import com.dineiro.service.CounterpartyService;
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
 * Counterparties (S4 — FR02; endpoints 9–11 per §6; DELETE lands in S6 —
 * Domain 4.9.3 logical/physical modes).
 */
@RestController
@RequestMapping("/api/counterparties")
public class CounterpartyController {

    private final CounterpartyService counterpartyService;

    public CounterpartyController(CounterpartyService counterpartyService) {
        this.counterpartyService = counterpartyService;
    }

    @PostMapping
    public ResponseEntity<CounterpartyResponse> create(@Valid @RequestBody CounterpartyRequest request) {
        CounterpartyResponse created = counterpartyService.create(request);
        return ResponseEntity.created(URI.create("/api/counterparties/" + created.id())).body(created);
    }

    @GetMapping
    public List<CounterpartyResponse> list(@RequestParam(defaultValue = "false") boolean includeInactive) {
        return counterpartyService.list(includeInactive);
    }

    @PutMapping("/{id}")
    public CounterpartyResponse update(@PathVariable UUID id, @Valid @RequestBody CounterpartyRequest request) {
        return counterpartyService.update(id, request);
    }

    /** Domain 4.9.3 (S6): mode=logical|physical required when the counterparty is in use. */
    @DeleteMapping("/{id}")
    public ResponseEntity<Void> delete(@PathVariable UUID id,
                                       @RequestParam(required = false) String mode) {
        counterpartyService.delete(id, mode);
        return ResponseEntity.noContent().build();
    }
}
