package com.kursova.fishingknowledge.webhook;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.kursova.fishingknowledge.repository.IndexerJobRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class IndexerJobQueueService {

    private final IndexerJobRepository indexerJobRepository;
    private final ObjectMapper objectMapper;

    public IndexerJobQueueService(IndexerJobRepository indexerJobRepository, ObjectMapper objectMapper) {
        this.indexerJobRepository = indexerJobRepository;
        this.objectMapper = objectMapper;
    }

    @Transactional
    public boolean enqueue(ParsedWebhookEvent event) {
        try {
            String changedPaths = objectMapper.writeValueAsString(event.changedPaths());
            int inserted = indexerJobRepository.enqueue(
                    event.projectId(),
                    event.ref(),
                    event.beforeSha(),
                    event.afterSha(),
                    changedPaths
            );
            return inserted > 0;
        } catch (JsonProcessingException exception) {
            throw new IllegalStateException("Не вдалося серіалізувати список змінених файлів.", exception);
        }
    }
}
