package com.boot41.cardplatform.service.ledger;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
@Slf4j
public class StatementExportWorker {

    private final StatementExportService statementExportService;

    @Scheduled(fixedDelayString = "${app.ledger.export.worker-delay-ms:5000}")
    public void pollQueuedExports() {
        try {
            statementExportService.processQueuedExports();
        } catch (Exception ex) {
            log.error("Statement export worker polling failed", ex);
        }
    }
}
