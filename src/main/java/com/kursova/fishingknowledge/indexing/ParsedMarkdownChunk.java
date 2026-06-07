package com.kursova.fishingknowledge.indexing;

import java.util.List;

public record ParsedMarkdownChunk(
        int startLine,
        int endLine,
        String content,
        List<WikiLink> wikiLinks
) {
}
