package com.dineiro.repository;

import com.dineiro.entity.SkippedOccurrence;
import java.time.LocalDate;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface SkippedOccurrenceRepository extends JpaRepository<SkippedOccurrence, UUID> {

    boolean existsByTemplateIdAndOccurrenceDate(UUID templateId, LocalDate occurrenceDate);

    void deleteByTemplateId(UUID templateId);
}
