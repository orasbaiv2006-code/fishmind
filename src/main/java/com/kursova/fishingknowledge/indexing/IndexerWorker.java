package com.kursova.fishingknowledge.indexing;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

@Component
@ConditionalOnProperty(name = "app.indexer.enabled", havingValue = "true")
public class IndexerWorker {

    private final IndexerJobProcessor indexerJobProcessor;

    public IndexerWorker(IndexerJobProcessor indexerJobProcessor) {
        this.indexerJobProcessor = indexerJobProcessor;
    }

    @Scheduled(fixedDelayString = "${app.indexer.poll-delay-ms:5000}")
    public void poll() {
        indexerJobProcessor.processNextPendingJob();
    }
}
