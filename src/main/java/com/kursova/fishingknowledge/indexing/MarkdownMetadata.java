package com.kursova.fishingknowledge.indexing;

import java.util.List;

public record MarkdownMetadata(
        String id,
        String title,
        String docType,
        String domain,
        String subdomain,
        String contentLanguage,
        String difficulty,
        String embeddingPriority,
        List<String> tags
) {
}
