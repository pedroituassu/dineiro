package com.dineiro.repository;

import com.dineiro.entity.Account;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;

public interface AccountRepository extends JpaRepository<Account, UUID> {

    boolean existsByName(String name);

    Optional<Account> findByName(String name);

    Page<Account> findAllByActive(boolean active, Pageable pageable);
}
