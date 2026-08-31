package com.dineiro.repository;

import com.dineiro.entity.RecurringTemplate;
import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface RecurringTemplateRepository extends JpaRepository<RecurringTemplate, UUID> {

    List<RecurringTemplate> findByCategoryId(UUID categoryId);

    boolean existsByCounterpartyId(UUID counterpartyId);

    List<RecurringTemplate> findByCounterpartyId(UUID counterpartyId);

    /**
     * Templates referencing the account as source or destination (Domain 4.9.2
     * physical deletion — the FK constraint must never surface to the client;
     * a template cannot survive without its account, so it is deleted with its
     * generated transactions and skipped occurrences).
     */
    @Query("select t from RecurringTemplate t "
            + "where t.sourceAccount.id = :id or t.destinationAccount.id = :id")
    List<RecurringTemplate> findBySourceAccountIdOrDestinationAccountId(@Param("id") UUID accountId);
}
