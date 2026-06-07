package com.kursova.fishingknowledge.indexing;

import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.List;

@Service
public class EmbeddingService {

    private static final int BATCH_SIZE = 20;
    private static final int MAX_ATTEMPTS = 3;

    private final EmbeddingClient embeddingClient;

    public EmbeddingService(EmbeddingClient embeddingClient) {
        this.embeddingClient = embeddingClient;
    }

    public List<Double> embedText(String text) {
        return embedTexts(List.of(text)).get(0);
    }

    public List<List<Double>> embedTexts(List<String> texts) {
        if (texts == null || texts.isEmpty()) {
            return List.of();
        }

        List<List<Double>> embeddings = new ArrayList<>();
        for (int start = 0; start < texts.size(); start += BATCH_SIZE) {
            int end = Math.min(start + BATCH_SIZE, texts.size());
            embeddings.addAll(callWithRetry(texts.subList(start, end)));
        }
        return embeddings;
    }

    public String embedTextAsPgVector(String text) {
        return PgVectorFormatter.format(embedText(text));
    }

    public String model() {
        return embeddingClient.model();
    }

    private List<List<Double>> callWithRetry(List<String> batch) {
        RuntimeException lastError = null;
        for (int attempt = 1; attempt <= MAX_ATTEMPTS; attempt++) {
            try {
                return embeddingClient.embed(batch);
            } catch (RuntimeException exception) {
                lastError = exception;
                sleepBeforeRetry(attempt);
            }
        }
        throw new IllegalStateException("Не вдалося отримати embeddings після 3 спроб.", lastError);
    }

    private void sleepBeforeRetry(int attempt) {
        try {
            Thread.sleep(500L * attempt);
        } catch (InterruptedException exception) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("Очікування retry для Gemini embeddings було перервано.", exception);
        }
    }
}
