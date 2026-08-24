package com.dineiro.service;

import com.dineiro.entity.Account;
import com.dineiro.entity.Currency;
import com.dineiro.entity.RecurringTemplate;
import com.dineiro.entity.Transaction;
import com.dineiro.entity.TransactionType;
import com.dineiro.exception.ApiException;
import com.dineiro.repository.CurrencyRepository;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.util.Locale;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;

/**
 * Materializes a generated occurrence into a real confirmed transaction
 * (S5 — Domain 4.6 "a mold of the transaction", Domain 4.7; ADR-004, ADR-011).
 * Used by the startup catch-up and the on-demand confirm endpoint. The
 * transaction inherits ALL template fields and carries {@code template_id}
 * (ADR-011) for idempotency and series deletion.
 */
@Component
public class GeneratedTransactionFactory {

    private static final int CONVERSION_SCALE = 10;

    private final CurrencyRepository currencyRepository;

    public GeneratedTransactionFactory(CurrencyRepository currencyRepository) {
        this.currencyRepository = currencyRepository;
    }

    public Transaction create(RecurringTemplate template, LocalDate occurrenceDate) {
        TransactionType type = template.getType();
        TransactionValidations.validateClosedSemantics(type, template.getSourceAccount(),
                template.getDestinationAccount());

        String currency = resolveCurrency(template);
        Transaction tx = new Transaction(
                template.getValue(), type, occurrenceDate, currency,
                template.getSourceCustom(), template.getDestinationCustom(),
                template.getSourceAccount(), template.getDestinationAccount(),
                template.getCategory(), template.getCounterparty(), true);
        tx.setTemplate(template); // ADR-011

        if (type == TransactionType.TRANSFER) {
            applyTransferConversion(tx, template.getSourceAccount(), template.getDestinationAccount());
        }
        return tx;
    }

    private String resolveCurrency(RecurringTemplate template) {
        if (template.getCurrency() != null && !template.getCurrency().isBlank()) {
            return template.getCurrency().trim().toUpperCase(Locale.ROOT);
        }
        if (template.getType() == TransactionType.TRANSFER) {
            return template.getSourceAccount().getCurrency().getCode();
        }
        if (template.getSourceAccount() != null) {
            return template.getSourceAccount().getCurrency().getCode();
        }
        if (template.getDestinationAccount() != null) {
            return template.getDestinationAccount().getCurrency().getCode();
        }
        return null;
    }

    /** Domain 4.1: same conversion as manual transfers; missing rate → 400 (real money moves). */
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
                            + ") before confirming this occurrence.", "currency");
        }
        BigDecimal baseValue = tx.getValue().multiply(sourceCurrency.getExchangeRateToBase());
        BigDecimal destinationValue = baseValue
                .divide(destinationCurrency.getExchangeRateToBase(), CONVERSION_SCALE, RoundingMode.HALF_UP)
                .stripTrailingZeros();
        tx.setDestinationValue(destinationValue);
    }

    private Currency requireCurrency(String code) {
        return currencyRepository.findByCode(code)
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "CURRENCY_NOT_FOUND",
                        "Currency not found."));
    }
}
