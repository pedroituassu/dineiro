package com.dineiro.controller;

import com.dineiro.dto.SettingsRequest;
import com.dineiro.dto.SettingsResponse;
import com.dineiro.service.SettingsService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import jakarta.validation.Valid;
import java.util.Locale;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * APP_SETTINGS (S2 — Domain 4.4; endpoint 24 per §6): base currency is a
 * persistent domain configuration; switching recalculates all rates.
 */
@RestController
@RequestMapping("/api/settings")
public class SettingsController {

    private final SettingsService settingsService;

    public SettingsController(SettingsService settingsService) {
        this.settingsService = settingsService;
    }

    @GetMapping
    @Operation(summary = "Get application settings (base currency)")
    @ApiResponses(@ApiResponse(responseCode = "200", description = "Settings"))
    public SettingsResponse get() {
        return settingsService.get();
    }

    @PutMapping
    @Operation(summary = "Switch the base currency (all rates recalculated; new base must have a rate)")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Base currency updated"),
            @ApiResponse(responseCode = "400", description = "New base currency has no defined rate")
    })
    public SettingsResponse set(@Valid @RequestBody SettingsRequest request) {
        return settingsService.setBaseCurrency(
                request.baseCurrency().trim().toUpperCase(Locale.ROOT));
    }
}
