package com.payflow.payment_service.ledger;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

@Component
class ReconciliationJob {
    private static final Logger log = LoggerFactory.getLogger(ReconciliationJob.class);
    private final ReconciliationService service;

    ReconciliationJob(ReconciliationService service) { this.service = service; }

    @Scheduled(fixedDelay = 300_000)
    void run() {
        var report = service.check();
        if (!report.healthy()) log.error("Ledger reconciliation FAILED: {}", report.violations());
    }
}
