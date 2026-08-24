package com.dineiro.service;

import com.dineiro.dto.CategoryRequest;
import com.dineiro.dto.CategoryResponse;
import com.dineiro.entity.Category;
import com.dineiro.entity.RecurringTemplate;
import com.dineiro.entity.Transaction;
import com.dineiro.exception.ApiException;
import com.dineiro.repository.CategoryRepository;
import com.dineiro.repository.RecurringTemplateRepository;
import com.dineiro.repository.TransactionRepository;
import java.util.List;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Categories (S4 — FR04; Domain 4.9.1).
 *
 * <ul>
 *   <li>Unlimited categories (name + color). The default <b>"Other"</b> category is
 *       created automatically on first use (app startup — idempotent) and is
 *       <b>never deletable</b> (nor renamable: reassignment depends on its name).</li>
 *   <li>Deleting a category is a direct PHYSICAL deletion with NO additional dialog
 *       (Domain 4.9.1): transactions AND recurring templates that reference it are
 *       reassigned to "Other" — no transaction is ever deleted.</li>
 * </ul>
 */
@Service
public class CategoryService {

    public static final String DEFAULT_CATEGORY_NAME = "Other";

    private final CategoryRepository categoryRepository;
    private final TransactionRepository transactionRepository;
    private final RecurringTemplateRepository recurringTemplateRepository;

    public CategoryService(CategoryRepository categoryRepository,
                           TransactionRepository transactionRepository,
                           RecurringTemplateRepository recurringTemplateRepository) {
        this.categoryRepository = categoryRepository;
        this.transactionRepository = transactionRepository;
        this.recurringTemplateRepository = recurringTemplateRepository;
    }

    /** Domain 4.9.1: the default "Other" category exists from first use; idempotent. */
    @Transactional
    public Category ensureDefaultCategory() {
        return categoryRepository.findByName(DEFAULT_CATEGORY_NAME)
                .orElseGet(() -> categoryRepository.save(new Category(DEFAULT_CATEGORY_NAME, "#9E9E9E")));
    }

    @Transactional
    public CategoryResponse create(CategoryRequest request) {
        if (categoryRepository.findByName(request.name()).isPresent()) {
            throw new ApiException(HttpStatus.CONFLICT, "DUPLICATE_NAME",
                    "Category name already exists.", "name");
        }
        Category category = categoryRepository.save(new Category(request.name(), request.color()));
        return toResponse(category);
    }

    @Transactional(readOnly = true)
    public List<CategoryResponse> list() {
        return categoryRepository.findAll().stream()
                .map(this::toResponse)
                .toList();
    }

    @Transactional
    public CategoryResponse update(UUID id, CategoryRequest request) {
        Category category = requireCategory(id);
        if (isDefault(category)) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "DEFAULT_CATEGORY_PROTECTED",
                    "The default \"Other\" category cannot be renamed.", "name");
        }
        categoryRepository.findByName(request.name())
                .filter(other -> !other.getId().equals(id))
                .ifPresent(other -> {
                    throw new ApiException(HttpStatus.CONFLICT, "DUPLICATE_NAME",
                            "Category name already exists.", "name");
                });
        category.setName(request.name());
        category.setColor(request.color());
        categoryRepository.save(category);
        return toResponse(category);
    }

    /**
     * Domain 4.9.1: physical deletion; transactions and recurring templates are
     * reassigned to the default "Other" category (created on demand); balances
     * are NOT affected (category is not part of the balance formula).
     */
    @Transactional
    public void delete(UUID id) {
        Category category = requireCategory(id);
        if (isDefault(category)) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "DEFAULT_CATEGORY_PROTECTED",
                    "The default \"Other\" category cannot be deleted.", "name");
        }
        Category other = ensureDefaultCategory();

        List<Transaction> transactions = transactionRepository.findByCategoryId(id);
        transactions.forEach(tx -> tx.setCategory(other));
        transactionRepository.saveAll(transactions);

        List<RecurringTemplate> templates = recurringTemplateRepository.findByCategoryId(id);
        templates.forEach(template -> template.setCategory(other));
        recurringTemplateRepository.saveAll(templates);

        categoryRepository.delete(category);
    }

    private boolean isDefault(Category category) {
        return DEFAULT_CATEGORY_NAME.equals(category.getName());
    }

    private Category requireCategory(UUID id) {
        return categoryRepository.findById(id)
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "CATEGORY_NOT_FOUND",
                        "Category not found."));
    }

    private CategoryResponse toResponse(Category category) {
        return new CategoryResponse(category.getId(), category.getName(), category.getColor());
    }
}
