package com.kursova.fishingknowledge.indexing;

import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.List;

@Component
public class LineChunker {

    private static final int DEFAULT_TARGET_TOKENS = 300;
    private static final int DEFAULT_OVERLAP_TOKENS = 50;

    public List<ChunkCandidate> chunk(String content, String language) {
        return chunk(content, language, DEFAULT_TARGET_TOKENS, DEFAULT_OVERLAP_TOKENS);
    }

    public List<ChunkCandidate> chunk(String content, String language, int targetTokens, int overlapTokens) {
        if (content == null || content.isBlank()) {
            return List.of();
        }

        String[] lines = content.split("\\R", -1);
        List<ChunkCandidate> chunks = new ArrayList<>();
        int start = 0;

        while (start < lines.length) {
            int tokenCount = 0;
            int end = start;
            while (end < lines.length && (tokenCount < targetTokens || end == start)) {
                tokenCount += approximateTokens(lines[end]);
                end++;
            }

            chunks.add(new ChunkCandidate(
                    start + 1,
                    end,
                    String.join(System.lineSeparator(), slice(lines, start, end)),
                    "block",
                    language
            ));

            if (end >= lines.length) {
                break;
            }
            start = overlapStart(lines, start, end, overlapTokens);
        }

        return chunks;
    }

    private int overlapStart(String[] lines, int chunkStart, int chunkEnd, int overlapTokens) {
        int tokens = 0;
        int cursor = chunkEnd - 1;
        while (cursor > chunkStart && tokens < overlapTokens) {
            tokens += approximateTokens(lines[cursor]);
            cursor--;
        }
        return Math.max(cursor + 1, chunkStart + 1);
    }

    private int approximateTokens(String line) {
        String trimmed = line == null ? "" : line.trim();
        if (trimmed.isEmpty()) {
            return 1;
        }
        return Math.max(1, trimmed.split("\\s+").length);
    }

    private String[] slice(String[] lines, int startInclusive, int endExclusive) {
        String[] result = new String[endExclusive - startInclusive];
        System.arraycopy(lines, startInclusive, result, 0, result.length);
        return result;
    }
}
