package com.kursova.fishingknowledge.search;

import java.util.UUID;

public record HybridSearchResult(
        UUID chunkId,
        String repoName,
        String filePath,
        int startLine,
        int endLine,
        String content,
        String sourceKind,
        String docId,
        String docType,
        String domain,
        String subdomain,
        String embeddingPriority,
        double vectorNorm,
        double fulltextNorm,
        double baseScore,
        double priorityMultiplier,
        double combinedScore
) {
}
