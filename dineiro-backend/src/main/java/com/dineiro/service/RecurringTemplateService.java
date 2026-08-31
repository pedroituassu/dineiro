package com.dineiro.service;

import com.dineiro.dto.ConfirmResponse;
import com.dineiro.dto.RecurringTemplateRequest;
import com.dineiro.dto.RecurringTemplateResponse;
import com.dineiro.entity.Account;
import com.dineiro.entity.Category;
import com.dineiro.entity.Counterparty;
import com.dineiro.entity.RecurrenceInterval;
import com.dineiro.entity.RecurringTemplate;
import com.dineiro.entity.SkippedOccurrence;
import com.dineiro.entity.Transaction;
import com.dineiro.entity.TransactionType;
import com.dineiro.exception.ApiException;
import com.dineiro.repository.AccountRepository;
import com.dineiro.repository.CategoryRepository;
import com.dineiro.repository.CounterpartyRepository;
import com.dineiro.repository.RecurringTemplateRepository;
import com.dineiro.repository.SkippedOccurrenceRepository;
import com.dineiro.repository.TransactionRepository;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Recurring templates (S5 — FR05; Domain 4.6, 4.7; ADR-004, ADR-005, ADR-011).
 *
 * <p>CRUD with the SAME source/destination structure and per-type validations as
 * one-off transactions (ADR-004). Confirmation (endpoint 20) creates REAL
 * confirmed transactions (with {@code template_id} — ADR-011) and recalculates
 * balances; the Domain 4.7 startup catch-up (ADR-005) is the automatic path.</p>
 */
@Service
public class RecurringTemplateService {

    private final RecurringTemplateRepository templateRepository;
    private final AccountRepository accountRepository;
    private final CategoryRepository categoryRepository;
    private final CounterpartyRepository counterpartyRepository;
    private final TransactionRepository transactionRepository;
    private final SkippedOccurrenceRepository skippedOccurrenceRepository;
    private final OccurrenceGenerator occurrenceGenerator;
    private final GeneratedTransactionFactory generatedTransactionFactory;
    private final BalanceRecalculationService balanceRecalculationService;

    public RecurringTemplateService(RecurringTemplateRepository templateRepository,
                                    AccountRepository accountRepository,
                                    CategoryRepository categoryRepository,
                                    CounterpartyRepository counterpartyRepository,
                                    TransactionRepository transactionRepository,
                                    SkippedOccurrenceRepository skippedOccurrenceRepository,
                                    OccurrenceGenerator occurrenceGenerator,
                                    GeneratedTransactionFactory generatedTransactionFactory,
                                    BalanceRecalculationService balanceRecalculationService) {
        this.templateRepository = templateRepository;
        this.accountRepository = accountRepository;
        this.categoryRepository = categoryRepository;
        this.counterpartyRepository = counterpartyRepository;
        this.transactionRepository = transactionRepository;
        this.skippedOccurrenceRepository = skippedOccurrenceRepository;
        this.occurrenceGenerator = occurrenceGenerator;
        this.generatedTransactionFactory = generatedTransactionFactory;
        this.balanceRecalculationService = balanceRecalculationService;
    }

    @Transactional
    public RecurringTemplateResponse create(RecurringTemplateRequest request) {
        RecurringTemplate template = buildTemplate(request);
        templateRepository.save(template);
        return toResponse(template);
    }

    /** Additive S8: occurrence dates within [start, end] for the simulation UI. */
    @Transactional(readOnly = true)
    public com.dineiro.dto.OccurrencesResponse occurrences(UUID templateId,
                                                           LocalDate start, LocalDate end) {
        RecurringTemplate template = requireTemplate(templateId);
        return new com.dineiro.dto.OccurrencesResponse(
                occurrenceGenerator.occurrences(template, start, end), template.isAutoConfirm());
    }

    @Transactional(readOnly = true)
    public List<RecurringTemplateResponse> list() {
        return templateRepository.findAll().stream().map(this::toResponse).toList();
    }

    @Transactional
    public RecurringTemplateResponse update(UUID id, RecurringTemplateRequest request) {
        RecurringTemplate template = requireTemplate(id);
        RecurringTemplate updated = buildTemplate(request);
        template.setValue(updated.getValue());
        template.setType(updated.getType());
        template.setStartDate(updated.getStartDate());
        template.setEndDate(updated.getEndDate());
        template.setOccurrenceCount(updated.getOccurrenceCount());
        template.setInterval(updated.getInterval());
        template.setAutoConfirm(updated.isAutoConfirm());
        template.setLastDayOfMonth(updated.isLastDayOfMonth());
        template.setCurrency(updated.getCurrency());
        template.setSourceAccount(updated.getSourceAccount());
        template.setDestinationAccount(updated.getDestinationAccount());
        template.setSourceCustom(updated.getSourceCustom());
        template.setDestinationCustom(updated.getDestinationCustom());
        template.setCategory(updated.getCategory());
        template.setCounterparty(updated.getCounterparty());
        templateRepository.save(template);
        return toResponse(template);
    }

    /**
     * On-demand confirmation (Domain 4.7 rule 3): with {@code occurrenceDate}
     * confirms that specific occurrence; without it, confirms ALL due
     * occurrences (date &lt;= today). Idempotent via ADR-011; skipped
     * occurrences are never confirmed (Domain 4.9.4).
     */
    @Transactional
    public ConfirmResponse confirm(UUID templateId, LocalDate occurrenceDate) {
        RecurringTemplate template = requireTemplate(templateId);
        if (occurrenceDate == null) {
            return confirmDue(template);
        }
        List<LocalDate> occurrences = occurrenceGenerator.occurrences(template,
                template.getStartDate(), occurrenceDate);
        if (!occurrences.contains(occurrenceDate)) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "INVALID_OCCURRENCE_DATE",
                    "The date " + occurrenceDate + " is not a valid occurrence of this template.",
                    "occurrenceDate");
        }
        if (skippedOccurrenceRepository.existsByTemplateIdAndOccurrenceDate(templateId, occurrenceDate)) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "OCCURRENCE_SKIPPED",
                    "This occurrence was skipped and can never be confirmed.", "occurrenceDate");
        }
        if (transactionRepository.existsByTemplateIdAndDateAndIsConfirmedTrue(templateId, occurrenceDate)) {
            // idempotent (ADR-011): already confirmed — return without duplicating
            return new ConfirmResponse(0, List.of());
        }
        Transaction tx = generatedTransactionFactory.create(template, occurrenceDate);
        transactionRepository.save(tx);
        recalcAffected(template);
        return new ConfirmResponse(1, List.of(tx.getId()));
    }

    private ConfirmResponse confirmDue(RecurringTemplate template) {
        LocalDate today = LocalDate.now();
        List<UUID> createdIds = new ArrayList<>();
        for (LocalDate occ : occurrenceGenerator.occurrences(template, template.getStartDate(), today)) {
            if (skippedOccurrenceRepository.existsByTemplateIdAndOccurrenceDate(template.getId(), occ)) {
                continue;
            }
            if (transactionRepository.existsByTemplateIdAndDateAndIsConfirmedTrue(template.getId(), occ)) {
                continue; // already confirmed (ADR-011 idempotency)
            }
            Transaction tx = generatedTransactionFactory.create(template, occ);
            transactionRepository.save(tx);
            createdIds.add(tx.getId());
        }
        if (!createdIds.isEmpty()) {
            recalcAffected(template);
        }
        return new ConfirmResponse(createdIds.size(), createdIds);
    }

    /**
     * Domain 4.9.4 (S6): occurrence deletion — ALWAYS physical; the user chooses the scope.
     * <ul>
     *   <li>{@code occurrence}: the selected occurrence is deleted/discarded and recorded
     *       in SKIPPED_OCCURRENCE so it is NEVER regenerated nor confirmed (not even by
     *       the Domain 4.7 catch-up).</li>
     *   <li>{@code series-from}: the selected occurrence and all subsequent ones are
     *       deleted and the series TERMINATED: {@code end_date = day before the
     *       deleted occurrence}.</li>
     *   <li>{@code all}: deletes the template and ALL confirmed transactions generated
     *       by it (balance recalculation); no future occurrence is generated.</li>
     * </ul>
     */
    @Transactional
    public void delete(UUID templateId, String scope, LocalDate date) {
        RecurringTemplate template = requireTemplate(templateId);
        if (scope == null) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "DELETE_SCOPE_REQUIRED",
                    "Choose a deletion scope: occurrence, series-from or all.", "scope");
        }
        switch (scope) {
            case "occurrence" -> deleteOccurrence(template, date);
            case "series-from" -> deleteSeriesFrom(template, date);
            case "all" -> deleteWholeSeries(template);
            default -> throw new ApiException(HttpStatus.BAD_REQUEST, "INVALID_DELETE_SCOPE",
                    "scope must be occurrence, series-from or all.", "scope");
        }
    }

    private void deleteOccurrence(RecurringTemplate template, LocalDate date) {
        if (date == null) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "OCCURRENCE_DATE_REQUIRED",
                    "scope=occurrence requires the date query parameter.", "date");
        }
        if (skippedOccurrenceRepository.existsByTemplateIdAndOccurrenceDate(template.getId(), date)) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "OCCURRENCE_ALREADY_SKIPPED",
                    "This occurrence was already deleted/skipped.", "date");
        }
        // Confirmed → delete the transaction (balance recalculation); unconfirmed → discard.
        transactionRepository.findByTemplateId(template.getId()).stream()
                .filter(tx -> tx.getDate().equals(date) && tx.isConfirmed())
                .findFirst()
                .ifPresent(tx -> {
                    transactionRepository.delete(tx);
                    recalcAffected(template);
                });
        // Never regenerated nor confirmed again (Domain 4.9.4)
        skippedOccurrenceRepository.save(new SkippedOccurrence(template, date));
    }

    private void deleteSeriesFrom(RecurringTemplate template, LocalDate date) {
        if (date == null) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "OCCURRENCE_DATE_REQUIRED",
                    "scope=series-from requires the date query parameter.", "date");
        }
        transactionRepository.findByTemplateId(template.getId()).stream()
                .filter(tx -> !tx.getDate().isBefore(date) && tx.isConfirmed())
                .forEach(tx -> {
                    transactionRepository.delete(tx);
                    recalcAffected(template);
                });
        // Terminate the series: end_date = the day before the deleted occurrence (4.9.4)
        template.setEndDate(date.minusDays(1));
        templateRepository.save(template);
    }

    private void deleteWholeSeries(RecurringTemplate template) {
        List<Transaction> generated = transactionRepository.findByTemplateId(template.getId()).stream()
                .filter(Transaction::isConfirmed)
                .toList();
        if (!generated.isEmpty()) {
            transactionRepository.deleteAll(generated);
            recalcAffected(template);
        }
        skippedOccurrenceRepository.deleteByTemplateId(template.getId()); // FK cleanup
        templateRepository.delete(template);
    }

    private RecurringTemplate buildTemplate(RecurringTemplateRequest request) {
        TransactionType type = TransactionType.valueOf(request.type().name());
        Account source = request.sourceAccountId() != null ? requireAccount(request.sourceAccountId()) : null;
        Account destination = request.destinationAccountId() != null ? requireAccount(request.destinationAccountId()) : null;
        Category category = requireCategory(request.categoryId());
        Counterparty counterparty = request.counterpartyId() != null
                ? requireCounterparty(request.counterpartyId()) : null;

        // Domain 4.1: value is always a positive magnitude (the type encodes direction)
        TransactionValidations.validatePositiveValue(request.value());

        // Filling rule BEFORE completeness: a saved counterparty fills the matching
        // free-text field, so the completeness check sees it (Domain 4.1).
        String sourceCustom = request.sourceCustom();
        String destinationCustom = request.destinationCustom();
        if (counterparty != null) {
            if (type == TransactionType.INCOME) {
                sourceCustom = counterparty.getName();
            } else if (type == TransactionType.EXPENSE) {
                destinationCustom = counterparty.getName();
            }
        }

        TransactionValidations.validateClosedSemantics(type, source, destination);
        TransactionValidations.validateCompleteness(type, source, destination, sourceCustom, destinationCustom);
        if (type == TransactionType.TRANSFER && counterparty != null) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "INVALID_COUNTERPARTY",
                    "TRANSFER templates cannot reference a counterparty.", "counterpartyId");
        }
        if (request.endDate() != null && request.endDate().isBefore(request.startDate())) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "INVALID_DATE_RANGE",
                    "endDate must not be before startDate.", "endDate");
        }
        if (request.occurrenceCount() != null && request.occurrenceCount() <= 0) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "INVALID_OCCURRENCE_COUNT",
                    "occurrenceCount must be a positive integer.", "occurrenceCount");
        }
        RecurrenceInterval interval = RecurrenceInterval.valueOf(request.interval().name());
        boolean lastDayOfMonth = Boolean.TRUE.equals(request.lastDayOfMonth());
        if (lastDayOfMonth && interval != RecurrenceInterval.MONTHLY) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "INVALID_INTERVAL",
                    "lastDayOfMonth applies only to MONTHLY recurrences.", "lastDayOfMonth");
        }

        // ADR-013: autoConfirm defaults to TRUE (implied automatic confirmation)
        boolean autoConfirm = request.autoConfirm() == null || request.autoConfirm();

        return new RecurringTemplate(
                request.value(), type, request.startDate(), request.endDate(), request.occurrenceCount(),
                interval, autoConfirm, lastDayOfMonth,
                request.currency(), sourceCustom, destinationCustom,
                source, destination, category, counterparty);
    }

    private void recalcAffected(RecurringTemplate template) {
        Account[] affected = {template.getSourceAccount(), template.getDestinationAccount()};
        for (Account account : affected) {
            if (account != null) {
                balanceRecalculationService.recalculate(requireAccount(account.getId()));
            }
        }
    }

    private RecurringTemplate requireTemplate(UUID id) {
        return templateRepository.findById(id)
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "TEMPLATE_NOT_FOUND",
                        "Recurring template not found."));
    }

    private Account requireAccount(UUID id) {
        return accountRepository.findById(id)
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "ACCOUNT_NOT_FOUND", "Account not found."));
    }

    private Category requireCategory(UUID id) {
        return categoryRepository.findById(id)
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "CATEGORY_NOT_FOUND", "Category not found."));
    }

    private Counterparty requireCounterparty(UUID id) {
        return counterpartyRepository.findById(id)
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "COUNTERPARTY_NOT_FOUND",
                        "Counterparty not found."));
    }

    private RecurringTemplateResponse toResponse(RecurringTemplate template) {
        return new RecurringTemplateResponse(
                template.getId(), template.getValue(), template.getType().name(),
                template.getStartDate(), template.getEndDate(), template.getOccurrenceCount(),
                template.getInterval().name(),
                template.isAutoConfirm(), template.isLastDayOfMonth(), template.getCurrency(),
                template.getSourceAccount() != null ? template.getSourceAccount().getId() : null,
                template.getDestinationAccount() != null ? template.getDestinationAccount().getId() : null,
                template.getSourceCustom(), template.getDestinationCustom(),
                template.getCategory() != null ? template.getCategory().getId() : null,
                template.getCounterparty() != null ? template.getCounterparty().getId() : null);
    }
}
