package com.kursova.fishingknowledge.indexing;

public record ChunkCandidate(
        int startLine,
        int endLine,
        String content,
        String chunkType,
        String language
) {
}
