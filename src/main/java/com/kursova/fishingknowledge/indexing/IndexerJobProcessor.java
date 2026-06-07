package com.kursova.fishingknowledge.indexing;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.kursova.fishingknowledge.domain.IndexerJob;
import com.kursova.fishingknowledge.gitlab.CompareResult;
import com.kursova.fishingknowledge.gitlab.GitLabApiClient;
import com.kursova.fishingknowledge.repository.IndexerJobRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.List;

@Service
public class IndexerJobProcessor {

    private static final Logger log = LoggerFactory.getLogger(IndexerJobProcessor.class);

    private final IndexerJobRepository indexerJobRepository;
    private final GitLabApiClient gitLabApiClient;
    private final ObjectMapper objectMapper;

    public IndexerJobProcessor(
            IndexerJobRepository indexerJobRepository,
            GitLabApiClient gitLabApiClient,
            ObjectMapper objectMapper
    ) {
        this.indexerJobRepository = indexerJobRepository;
        this.gitLabApiClient = gitLabApiClient;
        this.objectMapper = objectMapper;
    }

    @Transactional
    public void processNextPendingJob() {
        indexerJobRepository.findNextPendingForUpdate().ifPresent(this::processJob);
    }

    private void processJob(IndexerJob job) {
        indexerJobRepository.markProcessing(job.getId());
        try {
            List<String> changedPaths = changedPaths(job);
            log.info(
                    "Завдання індексатора {} для проєкту {}: ref={}, after={}, changed_paths={}",
                    job.getId(),
                    job.getProjectId(),
                    job.getRef(),
                    job.getAfterSha(),
                    changedPaths
            );

            indexerJobRepository.markDone(job.getId());
        } catch (Exception exception) {
            log.warn("Завдання індексатора {} завершилося помилкою.", job.getId(), exception);
            indexerJobRepository.markFailed(job.getId(), exception.getMessage());
        }
    }

    private List<String> changedPaths(IndexerJob job) throws Exception {
        List<String> fromWebhook = parseChangedPaths(job.getChangedPaths());
        if (!fromWebhook.isEmpty() || job.getBeforeSha() == null) {
            return fromWebhook;
        }

        CompareResult compare = gitLabApiClient.compare(job.getProjectId(), job.getBeforeSha(), job.getAfterSha());
        List<String> result = new ArrayList<>(compare.changedPaths());
        result.addAll(compare.removedPaths());
        return result;
    }

    private List<String> parseChangedPaths(String changedPathsJson) throws Exception {
        if (changedPathsJson == null || changedPathsJson.isBlank()) {
            return List.of();
        }
        return objectMapper.readValue(changedPathsJson, new TypeReference<>() {
        });
    }
}
