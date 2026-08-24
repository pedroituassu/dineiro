package com.dineiro.service;

import com.dineiro.dto.CounterpartyRequest;
import com.dineiro.dto.CounterpartyResponse;
import com.dineiro.entity.Counterparty;
import com.dineiro.exception.ApiException;
import com.dineiro.repository.CounterpartyRepository;
import java.util.Comparator;
import java.util.List;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Counterparties (S4 — FR02; Domain 4.8; ADR-006, ADR-009).
 *
 * <p>Counterparty = with whom/which entity the operation happened — ALWAYS
 * external; there is NO INTERNAL/EXTERNAL type field (ADR-006). Selection in
 * transaction creation populates both the FK and the free-text field (filling
 * rule — implemented in TransactionService, S3). Logical deletion
 * ({@code active=false}) hides from default lists (ADR-009); the physical/
 * logical delete endpoints land in S6 (Domain 4.9.3).</p>
 */
@Service
public class CounterpartyService {

    private final CounterpartyRepository counterpartyRepository;

    public CounterpartyService(CounterpartyRepository counterpartyRepository) {
        this.counterpartyRepository = counterpartyRepository;
    }

    @Transactional
    public CounterpartyResponse create(CounterpartyRequest request) {
        if (counterpartyRepository.findByName(request.name()).isPresent()) {
            throw new ApiException(HttpStatus.CONFLICT, "DUPLICATE_NAME",
                    "Counterparty name already exists.", "name");
        }
        return toResponse(counterpartyRepository.save(new Counterparty(request.name())));
    }

    @Transactional(readOnly = true)
    public List<CounterpartyResponse> list(boolean includeInactive) {
        return counterpartyRepository.findAll().stream()
                .filter(cp -> includeInactive || cp.isActive())
                .sorted(Comparator.comparing(Counterparty::getName))
                .map(this::toResponse)
                .toList();
    }

    @Transactional
    public CounterpartyResponse update(UUID id, CounterpartyRequest request) {
        Counterparty counterparty = requireCounterparty(id);
        counterpartyRepository.findByName(request.name())
                .filter(other -> !other.getId().equals(id))
                .ifPresent(other -> {
                    throw new ApiException(HttpStatus.CONFLICT, "DUPLICATE_NAME",
                            "Counterparty name already exists.", "name");
                });
        counterparty.setName(request.name());
        counterpartyRepository.save(counterparty);
        return toResponse(counterparty);
    }

    private Counterparty requireCounterparty(UUID id) {
        return counterpartyRepository.findById(id)
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "COUNTERPARTY_NOT_FOUND",
                        "Counterparty not found."));
    }

    private CounterpartyResponse toResponse(Counterparty counterparty) {
        return new CounterpartyResponse(counterparty.getId(), counterparty.getName(), counterparty.isActive());
    }
}
