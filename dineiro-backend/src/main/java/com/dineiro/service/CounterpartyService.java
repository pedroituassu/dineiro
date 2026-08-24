package com.dineiro.service;

import com.dineiro.dto.CounterpartyRequest;
import com.dineiro.dto.CounterpartyResponse;
import com.dineiro.entity.Account;
import com.dineiro.entity.Counterparty;
import com.dineiro.exception.ApiException;
import com.dineiro.repository.AccountRepository;
import com.dineiro.repository.CounterpartyRepository;
import com.dineiro.repository.RecurringTemplateRepository;
import com.dineiro.repository.TransactionRepository;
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
    private final TransactionRepository transactionRepository;
    private final RecurringTemplateRepository recurringTemplateRepository;
    private final AccountRepository accountRepository;
    private final BalanceRecalculationService balanceRecalculationService;

    public CounterpartyService(CounterpartyRepository counterpartyRepository,
                               TransactionRepository transactionRepository,
                               RecurringTemplateRepository recurringTemplateRepository,
                               AccountRepository accountRepository,
                               BalanceRecalculationService balanceRecalculationService) {
        this.counterpartyRepository = counterpartyRepository;
        this.transactionRepository = transactionRepository;
        this.recurringTemplateRepository = recurringTemplateRepository;
        this.accountRepository = accountRepository;
        this.balanceRecalculationService = balanceRecalculationService;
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

    /**
     * Domain 4.9.3 (S6): counterparty deletion.
     * <ul>
     *   <li>Never used → direct PHYSICAL deletion.</li>
     *   <li>Previously used → {@code mode} REQUIRED (4.9.5):
     *       {@code logical} (inactive — transactions AND templates keep the FK,
     *       free-text search keeps working via _custom) or {@code physical}
     *       (counterparty + all referencing TRANSACTIONS deleted with balance
     *       recalculation; referencing templates get {@code counterparty_id}
     *       nulled while the _custom free text remains).</li>
     * </ul>
     */
    @Transactional
    public void delete(UUID id, String mode) {
        Counterparty counterparty = requireCounterparty(id);
        boolean usedInTransactions = transactionRepository.existsByCounterpartyId(id);
        boolean usedInTemplates = recurringTemplateRepository.existsByCounterpartyId(id);
        if (!usedInTransactions && !usedInTemplates) {
            counterpartyRepository.delete(counterparty);
            return;
        }
        if (mode == null) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "DELETE_MODE_REQUIRED",
                    "Counterparty is in use; choose mode=logical or mode=physical.", "mode");
        }
        if (mode.equals("logical")) {
            counterparty.setActive(false); // 4.9.3 logical: disappears from the interface
            counterpartyRepository.save(counterparty);
            return;
        }
        if (mode.equals("physical")) {
            List<com.dineiro.entity.Transaction> referencing =
                    transactionRepository.findByCounterpartyId(id);
            java.util.LinkedHashSet<UUID> affectedAccounts = new java.util.LinkedHashSet<>();
            for (com.dineiro.entity.Transaction tx : referencing) {
                if (tx.getSourceAccount() != null) {
                    affectedAccounts.add(tx.getSourceAccount().getId());
                }
                if (tx.getDestinationAccount() != null) {
                    affectedAccounts.add(tx.getDestinationAccount().getId());
                }
            }
            transactionRepository.deleteAll(referencing);

            for (com.dineiro.entity.RecurringTemplate template
                    : recurringTemplateRepository.findByCounterpartyId(id)) {
                template.setCounterparty(null); // FK nulled; _custom free text kept (4.9.3)
                recurringTemplateRepository.save(template);
            }
            counterpartyRepository.delete(counterparty);
            for (UUID accountId : affectedAccounts) {
                balanceRecalculationService.recalculate(requireAccount(accountId));
            }
            return;
        }
        throw new ApiException(HttpStatus.BAD_REQUEST, "INVALID_DELETE_MODE",
                "mode must be 'logical' or 'physical'.", "mode");
    }

    private Counterparty requireCounterparty(UUID id) {
        return counterpartyRepository.findById(id)
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "COUNTERPARTY_NOT_FOUND",
                        "Counterparty not found."));
    }

    private Account requireAccount(UUID id) {
        return accountRepository.findById(id)
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "ACCOUNT_NOT_FOUND", "Account not found."));
    }

    private CounterpartyResponse toResponse(Counterparty counterparty) {
        return new CounterpartyResponse(counterparty.getId(), counterparty.getName(), counterparty.isActive());
    }
}
