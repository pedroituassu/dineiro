package com.dineiro.repository;

import com.dineiro.entity.Transaction;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface TransactionRepository extends JpaRepository<Transaction, UUID>,
        JpaSpecificationExecutor<Transaction> {

    List<Transaction> findByCategoryId(UUID categoryId);

    /** All confirmed transactions with date in [from, to] (forecast day-impacts). */
    @Query("select t from Transaction t where t.isConfirmed = true and t.date between :from and :to")
    List<Transaction> findConfirmedBetween(@Param("from") LocalDate from, @Param("to") LocalDate to);

    /** (templateId, date) pairs of confirmed GENERATED transactions (forecast de-dup). */
    @Query("select t.template.id, t.date from Transaction t "
            + "where t.isConfirmed = true and t.template is not null")
    List<Object[]> findConfirmedGeneratedPairs();

    /** ADR-011: catch-up idempotency — the occurrence is already a confirmed transaction. */
    boolean existsByTemplateIdAndDateAndIsConfirmedTrue(UUID templateId, LocalDate date);

    /**
     * Confirmed transactions with date &lt;= cutoff that impact the given account
     * (as source or destination) — the exact scope of the balance formula
     * (Domain 4.2/4.3: only confirmed, date &lt;= today; TRANSFER counts twice).
     */
    @Query("select t from Transaction t "
            + "where t.isConfirmed = true and t.date <= :cutoff "
            + "and (t.sourceAccount.id = :accountId or t.destinationAccount.id = :accountId)")
    List<Transaction> findConfirmedImpacting(@Param("accountId") UUID accountId,
                                             @Param("cutoff") LocalDate cutoff);
}
