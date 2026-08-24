package com.dineiro.service;

import com.dineiro.dto.PageResponse;
import com.dineiro.dto.TransactionRequest;
import com.dineiro.dto.TransactionResponse;
import com.dineiro.entity.Account;
import com.dineiro.entity.Category;
import com.dineiro.entity.Counterparty;
import com.dineiro.entity.Currency;
import com.dineiro.entity.Transaction;
import com.dineiro.entity.TransactionType;
import com.dineiro.exception.ApiException;
import com.dineiro.repository.AccountRepository;
import com.dineiro.repository.CategoryRepository;
import com.dineiro.repository.CounterpartyRepository;
import com.dineiro.repository.CurrencyRepository;
import com.dineiro.repository.TransactionRepository;
import jakarta.persistence.criteria.Join;
import jakarta.persistence.criteria.JoinType;
import jakarta.persistence.criteria.Predicate;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.UUID;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * One-off transactions (S3 — FR03, FR06; Domain 4.1, 4.2, 4.3; ADR-003, ADR-007, ADR-010).
 *
 * <ul>
 *   <li>Closed semantics per type with the EXACT spec validation messages
 *       (Domain 4.1); TRANSFER cross-currency conversion with 400 refusal when
 *       any involved rate is missing; destination side persisted (ADR-010).</li>
 *   <li>Filling rule: a saved counterparty populates BOTH {@code counterparty_id}
 *       and the matching free-text field, so free-text search survives deletion.</li>
 *   <li>After every write, the affected accounts (1 for INCOME/EXPENSE, 2 for
 *       TRANSFER; union of old+new on edit) are recalculated from zero in the
 *       SAME database transaction (Domain 4.3 rules 3/5, atomicity).</li>
 * </ul>
 */
@Service
public class TransactionService {

    private static final int CONVERSION_SCALE = 10;

    private final TransactionRepository transactionRepository;
    private final AccountRepository accountRepository;
    private final CategoryRepository categoryRepository;
    private final CounterpartyRepository counterpartyRepository;
    private final CurrencyRepository currencyRepository;
    private final BalanceRecalculationService balanceRecalculationService;

    public TransactionService(TransactionRepository transactionRepository,
                              AccountRepository accountRepository,
                              CategoryRepository categoryRepository,
                              CounterpartyRepository counterpartyRepository,
                              CurrencyRepository currencyRepository,
                              BalanceRecalculationService balanceRecalculationService) {
        this.transactionRepository = transactionRepository;
        this.accountRepository = accountRepository;
        this.categoryRepository = categoryRepository;
        this.counterpartyRepository = counterpartyRepository;
        this.currencyRepository = currencyRepository;
        this.balanceRecalculationService = balanceRecalculationService;
    }

    @Transactional
    public TransactionResponse create(TransactionRequest request) {
        TransactionType type = TransactionType.valueOf(request.type().name());
        Account source = request.sourceAccountId() != null ? requireAccount(request.sourceAccountId()) : null;
        Account destination = request.destinationAccountId() != null ? requireAccount(request.destinationAccountId()) : null;
        Category category = requireCategory(request.categoryId());
        Counterparty counterparty = request.counterpartyId() != null
                ? requireCounterparty(request.counterpartyId()) : null;

        validateClosedSemantics(type, source, destination);
        if (type == TransactionType.TRANSFER && counterparty != null) {
            // Domain 4.8 rule 3: transfers never use counterparties
            throw new ApiException(HttpStatus.BAD_REQUEST, "INVALID_COUNTERPARTY",
                    "TRANSFER transactions cannot reference a counterparty.", "counterpartyId");
        }

        String sourceCustom = request.sourceCustom();
        String destinationCustom = request.destinationCustom();
        String[] customs = applyFillingRule(type, counterparty, sourceCustom, destinationCustom);
        sourceCustom = customs[0];
        destinationCustom = customs[1];

        String currency = resolveCurrency(type, source, destination, request.currency());
        Transaction tx = new Transaction(request.value(), type, request.date(), currency,
                sourceCustom, destinationCustom, source, destination, category, counterparty, true);
        if (type == TransactionType.TRANSFER) {
            applyTransferConversion(tx, source, destination);
        }
        transactionRepository.save(tx);
        recalcAffected(source, destination);
        return toResponse(tx);
    }

    @Transactional
    public TransactionResponse update(UUID id, TransactionRequest request) {
        Transaction tx = requireTransaction(id);
        TransactionType type = TransactionType.valueOf(request.type().name());

        // Domain 4.3 rule 3 (edit): recalculate the UNION of old + new affected accounts
        Account oldSource = loadIfNotNull(tx.getSourceAccount());
        Account oldDestination = loadIfNotNull(tx.getDestinationAccount());

        Account source = request.sourceAccountId() != null ? requireAccount(request.sourceAccountId()) : null;
        Account destination = request.destinationAccountId() != null ? requireAccount(request.destinationAccountId()) : null;
        Category category = requireCategory(request.categoryId());
        Counterparty counterparty = request.counterpartyId() != null
                ? requireCounterparty(request.counterpartyId()) : null;

        validateClosedSemantics(type, source, destination);
        if (type == TransactionType.TRANSFER && counterparty != null) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "INVALID_COUNTERPARTY",
                    "TRANSFER transactions cannot reference a counterparty.", "counterpartyId");
        }

        String sourceCustom = request.sourceCustom();
        String destinationCustom = request.destinationCustom();
        String[] customs = applyFillingRule(type, counterparty, sourceCustom, destinationCustom);
        sourceCustom = customs[0];
        destinationCustom = customs[1];

        tx.setType(type);
        tx.setValue(request.value());
        tx.setDate(request.date());
        tx.setCurrency(resolveCurrency(type, source, destination, request.currency()));
        tx.setSourceAccount(source);
        tx.setDestinationAccount(destination);
        tx.setSourceCustom(sourceCustom);
        tx.setDestinationCustom(destinationCustom);
        tx.setCategory(category);
        tx.setCounterparty(counterparty);
        tx.setDestinationValue(null);
        tx.setDestinationCurrency(null);
        if (type == TransactionType.TRANSFER) {
            applyTransferConversion(tx, source, destination);
        }
        transactionRepository.save(tx);
        recalcAffected(oldSource, oldDestination, source, destination);
        return toResponse(tx);
    }

    @Transactional
    public void delete(UUID id) {
        Transaction tx = requireTransaction(id);
        Account source = loadIfNotNull(tx.getSourceAccount());
        Account destination = loadIfNotNull(tx.getDestinationAccount());
        transactionRepository.delete(tx);
        recalcAffected(source, destination);
    }

    @Transactional(readOnly = true)
    public TransactionResponse get(UUID id) {
        return toResponse(requireTransaction(id));
    }

    @Transactional(readOnly = true)
    public PageResponse<TransactionResponse> list(LocalDate dateFrom, LocalDate dateTo,
                                                  UUID categoryId, UUID accountId, UUID counterpartyId,
                                                  String q, Pageable pageable) {
        Specification<Transaction> spec = buildFilter(dateFrom, dateTo, categoryId, accountId, counterpartyId, q);
        Page<Transaction> page = transactionRepository.findAll(spec, pageable);
        return new PageResponse<>(
                page.getContent().stream().map(this::toResponse).toList(),
                page.getNumber() + 1, page.getSize(), page.getTotalElements(), page.getTotalPages());
    }

    // ------------------------------------------------------------------ internals

    private void validateClosedSemantics(TransactionType type, Account source, Account destination) {
        switch (type) {
            case INCOME -> {
                if (destination == null) {
                    throw new ApiException(HttpStatus.BAD_REQUEST, "INVALID_DESTINATION_ACCOUNT",
                            "For INCOME transactions, the Destination must be an internal account.",
                            "destinationAccountId");
                }
            }
            case EXPENSE -> {
                if (source == null) {
                    throw new ApiException(HttpStatus.BAD_REQUEST, "INVALID_SOURCE_ACCOUNT",
                            "For EXPENSE transactions, the Source must be an internal account.",
                            "sourceAccountId");
                }
            }
            case TRANSFER -> {
                if (source == null || destination == null || source.getId().equals(destination.getId())) {
                    throw new ApiException(HttpStatus.BAD_REQUEST, "INVALID_TRANSFER_ACCOUNTS",
                            "For TRANSFER transactions, Source and Destination must be internal and distinct accounts.",
                            "sourceAccountId");
                }
            }
        }
    }

    /**
     * Filling rule (Domain 4.1): selecting a saved counterparty populates BOTH the
     * {@code counterparty_id} FK and the corresponding free-text field with the
     * counterparty's name — free-text search keeps working after deletion.
     * Returns the resolved [sourceCustom, destinationCustom] pair.
     */
    private String[] applyFillingRule(TransactionType type, Counterparty counterparty,
                                      String sourceCustom, String destinationCustom) {
        if (counterparty != null) {
            if (type == TransactionType.INCOME) {
                sourceCustom = counterparty.getName();
            } else if (type == TransactionType.EXPENSE) {
                destinationCustom = counterparty.getName();
            }
        }
        return new String[]{sourceCustom, destinationCustom};
    }

    /**
     * Domain 4.1: currency optional — inherits the source wallet (destination for
     * INCOME); in TRANSFER the value is ALWAYS expressed in the source currency.
     */
    private String resolveCurrency(TransactionType type, Account source, Account destination, String explicit) {
        if (explicit != null && !explicit.isBlank()) {
            return explicit.trim().toUpperCase(Locale.ROOT);
        }
        if (type == TransactionType.TRANSFER) {
            return source.getCurrency().getCode();
        }
        if (source != null) {
            return source.getCurrency().getCode();
        }
        if (destination != null) {
            return destination.getCurrency().getCode();
        }
        return null;
    }

    /**
     * Domain 4.1 (cross-currency transfer): {@code base_value = value × rate(source)};
     * {@code destination_value = base_value ÷ rate(destination)}. Refused with 400 when
     * any involved currency has no defined rate (the 1:1 fallback would corrupt balances).
     * The destination side is persisted (ADR-010) for deterministic recalculation.
     */
    private void applyTransferConversion(Transaction tx, Account source, Account destination) {
        String sourceCode = source.getCurrency().getCode();
        String destinationCode = destination.getCurrency().getCode();
        tx.setDestinationCurrency(destinationCode);
        if (sourceCode.equals(destinationCode)) {
            tx.setDestinationValue(tx.getValue());
            return;
        }
        Currency sourceCurrency = requireCurrency(sourceCode);
        Currency destinationCurrency = requireCurrency(destinationCode);
        if (sourceCurrency.getExchangeRateToBase() == null || destinationCurrency.getExchangeRateToBase() == null) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "MISSING_EXCHANGE_RATE",
                    "Define the exchange rate of currency " + sourceCode + " (or " + destinationCode
                            + ") before creating this transfer.", "currency");
        }
        BigDecimal baseValue = tx.getValue().multiply(sourceCurrency.getExchangeRateToBase());
        BigDecimal destinationValue = baseValue
                .divide(destinationCurrency.getExchangeRateToBase(), CONVERSION_SCALE, RoundingMode.HALF_UP)
                .stripTrailingZeros();
        tx.setDestinationValue(destinationValue);
    }

    /** Domain 4.3: recalculate affected accounts (1 for INCOME/EXPENSE, 2 for TRANSFER). */
    private void recalcAffected(Account... accounts) {
        Set<UUID> ids = new LinkedHashSet<>();
        for (Account a : accounts) {
            if (a != null) {
                ids.add(a.getId());
            }
        }
        for (UUID id : ids) {
            balanceRecalculationService.recalculate(requireAccount(id));
        }
    }

    private Account loadIfNotNull(Account account) {
        return account == null ? null : requireAccount(account.getId());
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
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "COUNTERPARTY_NOT_FOUND", "Counterparty not found."));
    }

    private Currency requireCurrency(String code) {
        return currencyRepository.findByCode(code)
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "CURRENCY_NOT_FOUND", "Currency not found."));
    }

    private Transaction requireTransaction(UUID id) {
        return transactionRepository.findById(id)
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "TRANSACTION_NOT_FOUND", "Transaction not found."));
    }

    /** FR06 filters: dateFrom, dateTo, categoryId, accountId, counterpartyId, q. */
    private Specification<Transaction> buildFilter(LocalDate dateFrom, LocalDate dateTo,
                                                   UUID categoryId, UUID accountId, UUID counterpartyId,
                                                   String q) {
        return (root, query, cb) -> {
            List<Predicate> predicates = new ArrayList<>();
            if (dateFrom != null) {
                predicates.add(cb.greaterThanOrEqualTo(root.get("date"), dateFrom));
            }
            if (dateTo != null) {
                predicates.add(cb.lessThanOrEqualTo(root.get("date"), dateTo));
            }
            if (categoryId != null) {
                predicates.add(cb.equal(root.get("category").get("id"), categoryId));
            }
            if (accountId != null) {
                predicates.add(cb.or(
                        cb.equal(root.get("sourceAccount").get("id"), accountId),
                        cb.equal(root.get("destinationAccount").get("id"), accountId)));
            }
            if (counterpartyId != null) {
                predicates.add(cb.equal(root.get("counterparty").get("id"), counterpartyId));
            }
            if (q != null && !q.isBlank()) {
                String like = "%" + q.toLowerCase(Locale.ROOT) + "%";
                Join<Transaction, Counterparty> counterpartyJoin = root.join("counterparty", JoinType.LEFT);
                predicates.add(cb.or(
                        cb.like(cb.lower(root.get("sourceCustom")), like),
                        cb.like(cb.lower(root.get("destinationCustom")), like),
                        cb.like(cb.lower(counterpartyJoin.get("name")), like)));
            }
            return cb.and(predicates.toArray(new Predicate[0]));
        };
    }

    private TransactionResponse toResponse(Transaction tx) {
        return new TransactionResponse(
                tx.getId(), tx.getType().name(), tx.getValue(), tx.getCurrency(),
                tx.getDestinationValue(), tx.getDestinationCurrency(), tx.getDate(),
                tx.getSourceAccount() != null ? tx.getSourceAccount().getId() : null,
                tx.getDestinationAccount() != null ? tx.getDestinationAccount().getId() : null,
                tx.getSourceCustom(), tx.getDestinationCustom(),
                tx.getCategory() != null ? tx.getCategory().getId() : null,
                tx.getCounterparty() != null ? tx.getCounterparty().getId() : null,
                tx.isConfirmed(), tx.getCreatedAt());
    }
}
