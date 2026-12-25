package com.soukly.listing.imports;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.UUID;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.EnableScheduling;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * Deletes the photo copies of the imports with nothing left to fix, or older than
 * {@link ImportProperties#filesTtl()}, and marks FAILED the imports a stop of the service left running (PRO-02).
 */
@Component
@EnableScheduling
class ImportCleanup {

    private static final Logger log = LoggerFactory.getLogger(ImportCleanup.class);
    /** An import makes at most 300 drafts: one still running after this was stopped with the service. */
    static final Duration STALE_AFTER = Duration.ofHours(2);

    private final ImportRepository repository;
    private final ImportService imports;
    private final ImportProperties properties;
    private final Clock clock;

    ImportCleanup(ImportRepository repository, ImportService imports, ImportProperties properties, Clock clock) {
        this.repository = repository;
        this.imports = imports;
        this.properties = properties;
        this.clock = clock;
    }

    @Scheduled(fixedDelayString = "${soukly.listing.imports.cleanup-interval:PT10M}", initialDelayString = "PT1M")
    void cleanUp() {
        Instant now = clock.instant();
        int failed = repository.failStale(now.minus(STALE_AFTER), now);
        int deleted = 0;
        for (UUID id : repository.withFilesToDelete(now.minus(properties.filesTtl()))) {
            imports.delete(imports.directory(id));
            repository.filesDeleted(id, now);
            deleted++;
        }
        if (failed > 0 || deleted > 0) {
            log.info("Imports cleaned up: {} stopped, {} with their files deleted", failed, deleted);
        }
    }
}
