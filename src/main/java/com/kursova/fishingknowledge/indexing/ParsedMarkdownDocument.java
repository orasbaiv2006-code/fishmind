package com.kursova.fishingknowledge.indexing;

import java.util.List;

public record ParsedMarkdownDocument(
        MarkdownMetadata metadata,
        List<ParsedMarkdownChunk> chunks,
        List<WikiLink> wikiLinks
) {
}
