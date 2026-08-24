package com.dineiro.config;

import com.dineiro.service.AutoConfirmCatchUpService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.stereotype.Component;

/**
 * Domain 4.7 / ADR-005: automatic confirmation by CATCH-UP AT STARTUP.
 * Idempotent — no pending confirmation is lost, it just happens on the next run.
 */
@Component
public class AutoConfirmCatchUpRunner implements ApplicationRunner {

    private static final Logger log = LoggerFactory.getLogger(AutoConfirmCatchUpRunner.class);

    private final AutoConfirmCatchUpService catchUpService;

    public AutoConfirmCatchUpRunner(AutoConfirmCatchUpService catchUpService) {
        this.catchUpService = catchUpService;
    }

    @Override
    public void run(ApplicationArguments args) {
        int confirmed = catchUpService.catchUpDue();
        if (confirmed > 0) {
            log.info("autoConfirm catch-up confirmed {} due occurrence(s)", confirmed);
        }
    }
}
