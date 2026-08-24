package com.dineiro.controller;

import com.dineiro.dto.AccountRequest;
import com.dineiro.dto.AccountResponse;
import com.dineiro.dto.PageResponse;
import com.dineiro.dto.RecalcResponse;
import com.dineiro.service.AccountService;
import com.dineiro.service.PaginationSupport;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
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
    @Operation(summary = "Create an account (unique name, initial balance, currency, color)")
    @ApiResponses({
            @ApiResponse(responseCode = "201", description = "Created"),
            @ApiResponse(responseCode = "400", description = "Validation error"),
            @ApiResponse(responseCode = "409", description = "Duplicate name")
    })
    public ResponseEntity<AccountResponse> create(@Valid @RequestBody AccountRequest request) {
        AccountResponse created = accountService.create(request);
        return ResponseEntity.created(URI.create("/api/accounts/" + created.id())).body(created);
    }

    @GetMapping
    @Operation(summary = "List active accounts (?includeInactive=true to include inactive)")
    @ApiResponses(@ApiResponse(responseCode = "200", description = "Paginated accounts"))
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
    @Operation(summary = "Audit: recalculate all account balances from zero (Domain 4.3 rule 7)")
    @ApiResponses(@ApiResponse(responseCode = "200", description = "Recalculated balances"))
    public RecalcResponse recalc() {
        return accountService.recalcAll();
    }

    @GetMapping("/{id}")
    @Operation(summary = "Get an account")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Account"),
            @ApiResponse(responseCode = "404", description = "Not found")
    })
    public AccountResponse get(@PathVariable UUID id) {
        return accountService.get(id);
    }

    @PutMapping("/{id}")
    @Operation(summary = "Update an account (initial_balance change triggers recalculation)")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Updated account"),
            @ApiResponse(responseCode = "400", description = "Validation error"),
            @ApiResponse(responseCode = "404", description = "Not found"),
            @ApiResponse(responseCode = "409", description = "Duplicate name")
    })
    public AccountResponse update(@PathVariable UUID id, @Valid @RequestBody AccountRequest request) {
        return accountService.update(id, request);
    }

    /** Domain 4.9.2 (S6): mode=logical|physical required when the account has history. */
    @DeleteMapping("/{id}")
    @Operation(summary = "Delete an account (mode=logical|physical required with history)")
    @ApiResponses({
            @ApiResponse(responseCode = "204", description = "Deleted"),
            @ApiResponse(responseCode = "400", description = "mode required or invalid"),
            @ApiResponse(responseCode = "404", description = "Not found")
    })
    public ResponseEntity<Void> delete(@PathVariable UUID id,
                                       @RequestParam(required = false) String mode) {
        accountService.delete(id, mode);
        return ResponseEntity.noContent().build();
    }
}
