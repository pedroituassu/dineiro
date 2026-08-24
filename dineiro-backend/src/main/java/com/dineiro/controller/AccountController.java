package com.dineiro.controller;

import com.dineiro.dto.AccountRequest;
import com.dineiro.dto.AccountResponse;
import com.dineiro.dto.PageResponse;
import com.dineiro.dto.RecalcResponse;
import com.dineiro.service.AccountService;
import com.dineiro.service.PaginationSupport;
import jakarta.validation.Valid;
import java.net.URI;
import java.util.Set;
import java.util.UUID;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * Accounts (S2 — FR01; endpoints 1–4 and 25 per §6).
 */
@RestController
@RequestMapping("/api/accounts")
public class AccountController {

    private static final Set<String> SORTABLE = Set.of("name", "createdAt");

    private final AccountService accountService;

    public AccountController(AccountService accountService) {
        this.accountService = accountService;
    }

    @PostMapping
    public ResponseEntity<AccountResponse> create(@Valid @RequestBody AccountRequest request) {
        AccountResponse created = accountService.create(request);
        return ResponseEntity.created(URI.create("/api/accounts/" + created.id())).body(created);
    }

    @GetMapping
    public PageResponse<AccountResponse> list(
            @RequestParam(defaultValue = "1") int page,
            @RequestParam(defaultValue = "20") int size,
            @RequestParam(defaultValue = "name,asc") String sort,
            @RequestParam(defaultValue = "false") boolean includeInactive) {
        return accountService.list(includeInactive,
                PaginationSupport.pageRequest(page, size, sort, SORTABLE));
    }

    /** Domain 4.3 rule 7: audit — recalculate all balances from zero. */
    @GetMapping("/recalc")
    public RecalcResponse recalc() {
        return accountService.recalcAll();
    }

    @GetMapping("/{id}")
    public AccountResponse get(@PathVariable UUID id) {
        return accountService.get(id);
    }

    @PutMapping("/{id}")
    public AccountResponse update(@PathVariable UUID id, @Valid @RequestBody AccountRequest request) {
        return accountService.update(id, request);
    }

    /** Domain 4.9.2 (S6): mode=logical|physical required when the account has history. */
    @org.springframework.web.bind.annotation.DeleteMapping("/{id}")
    public ResponseEntity<Void> delete(@PathVariable UUID id,
                                       @RequestParam(required = false) String mode) {
        accountService.delete(id, mode);
        return ResponseEntity.noContent().build();
    }
}
