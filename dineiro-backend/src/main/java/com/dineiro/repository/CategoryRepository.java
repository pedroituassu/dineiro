package com.dineiro.repository;

import com.dineiro.entity.Category;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface CategoryRepository extends JpaRepository<Category, UUID> {

    java.util.Optional<Category> findByName(String name);
}
