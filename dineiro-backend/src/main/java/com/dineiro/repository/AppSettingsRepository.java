package com.dineiro.repository;

import com.dineiro.entity.AppSettings;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface AppSettingsRepository extends JpaRepository<AppSettings, UUID> {
}
