package com.kursova.fishingknowledge.indexing;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.web.reactive.function.client.WebClient;

import java.util.List;

@Service
public class GeminiEmbeddingClient implements EmbeddingClient {

    private static final int MAX_BATCH_SIZE = 20;

    private final String apiKey;
    private final String embeddingModel;
    private final int embeddingDimensions;
    private final WebClient webClient;

    public GeminiEmbeddingClient(
            @Value("${gemini.api.key:${GEMINI_API_KEY:}}") String apiKey,
            @Value("${gemini.embedding.model:gemini-embedding-001}") String embeddingModel,
            @Value("${gemini.embedding.dimensions:768}") int embeddingDimensions,
            @Value("${gemini.base-url:https://generativelanguage.googleapis.com/v1beta}") String baseUrl,
            WebClient.Builder webClientBuilder
    ) {
        this.apiKey = apiKey;
        this.embeddingModel = embeddingModel;
        this.embeddingDimensions = embeddingDimensions;
        this.webClient = webClientBuilder
                .baseUrl(baseUrl)
                .build();
    }

    @Override
    public List<List<Double>> embed(List<String> texts) {
        if (texts == null || texts.isEmpty()) {
            return List.of();
        }
        if (texts.size() > MAX_BATCH_SIZE) {
            throw new IllegalArgumentException("Один batch Gemini embeddings не може містити більше 20 фрагментів.");
        }
        if (apiKey == null || apiKey.isBlank()) {
            throw new IllegalStateException("Gemini API key не задано. Вкажіть gemini.api.key або GEMINI_API_KEY.");
        }

        return texts.stream()
                .map(this::embedOne)
                .toList();
    }

    private List<Double> embedOne(String text) {
        EmbeddingResponse response = webClient.post()
                .uri(uriBuilder -> uriBuilder
                        .path("/models/{model}:embedContent")
                        .queryParam("key", apiKey)
                        .build(embeddingModel))
                .bodyValue(new EmbeddingRequest(
                        modelPath(),
                        new GeminiContent(List.of(new GeminiPart(text))),
                        "SEMANTIC_SIMILARITY",
                        embeddingDimensions
                ))
                .retrieve()
                .bodyToMono(EmbeddingResponse.class)
                .block();

        if (response == null || response.embedding() == null || response.embedding().values() == null) {
            throw new IllegalStateException("Gemini API повернув некоректну відповідь для embeddings.");
        }

        List<Double> values = response.embedding().values();
        validateDimensions(values);
        return values;
    }

    @Override
    public String model() {
        return embeddingModel;
    }

    private String modelPath() {
        return "models/" + embeddingModel;
    }

    private void validateDimensions(List<Double> values) {
        if (values == null || values.size() != embeddingDimensions) {
            throw new IllegalStateException(
                    "Gemini embedding має повернути %d вимірів, але отримано %d."
                            .formatted(embeddingDimensions, values == null ? 0 : values.size())
            );
        }
    }

    private record EmbeddingRequest(String model, GeminiContent content, String taskType, int outputDimensionality) {
    }

    private record GeminiContent(List<GeminiPart> parts) {
    }

    private record GeminiPart(String text) {
    }

    private record EmbeddingResponse(GeminiEmbedding embedding) {
    }

    private record GeminiEmbedding(List<Double> values) {
    }
}
