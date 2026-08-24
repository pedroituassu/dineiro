package com.dineiro.repository;

import com.dineiro.entity.SkippedOccurrence;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface SkippedOccurrenceRepository extends JpaRepository<SkippedOccurrence, UUID> {
}
