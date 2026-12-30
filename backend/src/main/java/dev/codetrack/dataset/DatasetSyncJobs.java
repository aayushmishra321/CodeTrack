package dev.codetrack.dataset;

import dev.codetrack.common.ApiExceptionHandler.ConflictException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/** Startup recovery, optional startup import (CLI use), and scheduled incremental sync. */
@Component
public class DatasetSyncJobs {
    private static final Logger log = LoggerFactory.getLogger(DatasetSyncJobs.class);
    private final DatasetImportService importer;
    private final DatasetProperties props;

    public DatasetSyncJobs(DatasetImportService importer, DatasetProperties props) { this.importer = importer; this.props = props; }

    @EventListener(ApplicationReadyEvent.class)
    public void onReady() {
        importer.recoverStale();
        if (props.runOnStartup()) importer.run(DatasetImportService.Mode.FULL, DatasetImportService.Trigger.CLI);
    }

    @Scheduled(cron = "${codetrack.dataset.sync-cron:-}")
    public void scheduled() {
        try { importer.run(DatasetImportService.Mode.INCREMENTAL, DatasetImportService.Trigger.SCHEDULED); }
        catch (ConflictException e) { log.info("Scheduled sync skipped: {}", e.getMessage()); }
    }
}
