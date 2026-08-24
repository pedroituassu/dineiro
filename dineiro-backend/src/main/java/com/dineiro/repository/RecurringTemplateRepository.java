package com.dineiro.repository;

import com.dineiro.entity.RecurringTemplate;
import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface RecurringTemplateRepository extends JpaRepository<RecurringTemplate, UUID> {

    List<RecurringTemplate> findByCategoryId(UUID categoryId);

    boolean existsByCounterpartyId(UUID counterpartyId);

    List<RecurringTemplate> findByCounterpartyId(UUID counterpartyId);
}
