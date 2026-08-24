package com.dineiro.config;

import com.dineiro.service.CategoryService;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.stereotype.Component;

/**
 * Domain 4.9.1: the default "Other" category is created automatically on first
 * use. The first use of the app is the natural moment; the operation is
 * idempotent (find-or-create) and also performed lazily by CategoryService
 * when a deletion needs a reassignment target.
 */
@Component
public class DefaultCategoryInitializer implements ApplicationRunner {

    private final CategoryService categoryService;

    public DefaultCategoryInitializer(CategoryService categoryService) {
        this.categoryService = categoryService;
    }

    @Override
    public void run(ApplicationArguments args) {
        categoryService.ensureDefaultCategory();
    }
}
