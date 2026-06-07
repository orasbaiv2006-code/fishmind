package com.kursova.fishingknowledge.indexing;

import java.util.UUID;

public record MarkdownIndexingResult(
        String docId,
        int chunksIndexed,
        int linksIndexed,
        UUID firstChunkId
) {
}
