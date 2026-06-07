package com.kursova.fishingknowledge.indexing;

import org.springframework.stereotype.Component;
import org.yaml.snakeyaml.Yaml;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

@Component
public class MarkdownChunker {

    private static final Pattern OBSIDIAN_COMMENT = Pattern.compile("(?s)%%.*?%%");
    private static final Pattern WIKI_LINK = Pattern.compile("!??\\[\\[([^\\]|#]+)(?:#[^\\]|]+)?(?:\\|([^\\]]+))?]]");

    public ParsedMarkdownDocument parse(String content) {
        if (content == null || content.isBlank()) {
            throw new IllegalArgumentException("Markdown-документ порожній.");
        }

        FrontmatterSplit split = splitFrontmatter(content);
        MarkdownMetadata metadata = parseMetadata(split.frontmatter());
        String preparedBody = normalizeCallouts(removeObsidianComments(split.body()));
        List<ParsedMarkdownChunk> chunks = splitBySecondLevelHeadings(preparedBody, split.bodyStartLine());
        List<WikiLink> documentLinks = chunks.stream()
                .flatMap(chunk -> chunk.wikiLinks().stream())
                .distinct()
                .toList();

        return new ParsedMarkdownDocument(metadata, chunks, documentLinks);
    }

    /**
     * Сумісний метод для старого індексатора: повертає лише текстові chunks без метаданих.
     */
    public List<ChunkCandidate> chunk(String content) {
        return parse(content).chunks().stream()
                .map(chunk -> new ChunkCandidate(
                        chunk.startLine(),
                        chunk.endLine(),
                        chunk.content(),
                        "doc",
                        "markdown"
                ))
                .toList();
    }

    private FrontmatterSplit splitFrontmatter(String content) {
        String[] lines = content.split("\\R", -1);
        if (lines.length < 3 || !"---".equals(lines[0].trim())) {
            throw new IllegalArgumentException("Markdown-документ повинен починатися YAML-фронтматером.");
        }

        for (int index = 1; index < lines.length; index++) {
            if ("---".equals(lines[index].trim())) {
                String frontmatter = String.join(System.lineSeparator(), slice(lines, 1, index));
                String body = String.join(System.lineSeparator(), slice(lines, index + 1, lines.length));
                return new FrontmatterSplit(frontmatter, body, index + 2);
            }
        }
        throw new IllegalArgumentException("YAML-фронтматер не закритий другим рядком ---.");
    }

    @SuppressWarnings("unchecked")
    private MarkdownMetadata parseMetadata(String frontmatter) {
        Object loaded = new Yaml().load(frontmatter);
        if (!(loaded instanceof Map<?, ?> raw)) {
            throw new IllegalArgumentException("YAML-фронтматер має бути об'єктом ключ-значення.");
        }

        Map<String, Object> metadata = (Map<String, Object>) raw;
        String id = required(metadata, "id");
        String title = required(metadata, "title");
        String domain = required(metadata, "domain");
        String embeddingPriority = value(metadata, "embedding_priority", "normal");

        return new MarkdownMetadata(
                id,
                title,
                value(metadata, "type", "concept"),
                domain,
                value(metadata, "subdomain", null),
                value(metadata, "language", "uk"),
                value(metadata, "difficulty", null),
                embeddingPriority,
                tags(metadata.get("tags"))
        );
    }

    private String removeObsidianComments(String body) {
        return OBSIDIAN_COMMENT.matcher(body).replaceAll("");
    }

    private String normalizeCallouts(String body) {
        String[] lines = body.split("\\R", -1);
        for (int index = 0; index < lines.length; index++) {
            lines[index] = lines[index].replaceFirst("^>\\s*\\[![^\\]]+]\\s*", "> ");
        }
        return String.join(System.lineSeparator(), lines);
    }

    private String normalizeWikiLinks(String body) {
        Matcher matcher = WIKI_LINK.matcher(body);
        StringBuilder result = new StringBuilder();
        while (matcher.find()) {
            String target = matcher.group(1).trim();
            String alias = matcher.group(2) == null ? null : matcher.group(2).trim();
            matcher.appendReplacement(result, Matcher.quoteReplacement(alias == null || alias.isBlank() ? target : alias));
        }
        matcher.appendTail(result);
        return result.toString();
    }

    private List<ParsedMarkdownChunk> splitBySecondLevelHeadings(String body, int bodyStartLine) {
        String[] lines = body.split("\\R", -1);
        List<ParsedMarkdownChunk> chunks = new ArrayList<>();
        int start = 0;
        for (int index = 0; index < lines.length; index++) {
            if (index > start && lines[index].startsWith("## ")) {
                addChunk(chunks, lines, start, index, bodyStartLine);
                start = index;
            }
        }
        addChunk(chunks, lines, start, lines.length, bodyStartLine);
        return chunks;
    }

    private void addChunk(List<ParsedMarkdownChunk> chunks, String[] lines, int start, int end, int bodyStartLine) {
        String rawText = String.join(System.lineSeparator(), slice(lines, start, end)).trim();
        if (!rawText.isBlank()) {
            chunks.add(new ParsedMarkdownChunk(
                    bodyStartLine + start,
                    bodyStartLine + end - 1,
                    normalizeWikiLinks(rawText),
                    extractWikiLinks(rawText)
            ));
        }
    }

    private List<WikiLink> extractWikiLinks(String text) {
        Matcher matcher = WIKI_LINK.matcher(text);
        Set<WikiLink> links = new LinkedHashSet<>();
        while (matcher.find()) {
            String target = matcher.group(1).trim();
            String alias = matcher.group(2) == null ? null : matcher.group(2).trim();
            if (!target.startsWith("code-repo:")) {
                links.add(new WikiLink(target, alias));
            }
        }
        return List.copyOf(links);
    }

    private String required(Map<String, Object> metadata, String key) {
        String value = value(metadata, key, null);
        if (value == null || value.isBlank()) {
            throw new IllegalArgumentException("У YAML-фронтматері відсутнє обов'язкове поле: " + key);
        }
        return value;
    }

    private String value(Map<String, Object> metadata, String key, String defaultValue) {
        Object value = metadata.get(key);
        return value == null ? defaultValue : String.valueOf(value);
    }

    private List<String> tags(Object value) {
        if (value instanceof List<?> list) {
            return list.stream().map(String::valueOf).toList();
        }
        if (value instanceof String text && !text.isBlank()) {
            return List.of(text.split("\\s*,\\s*"));
        }
        return List.of();
    }

    private String[] slice(String[] lines, int startInclusive, int endExclusive) {
        String[] result = new String[Math.max(0, endExclusive - startInclusive)];
        System.arraycopy(lines, startInclusive, result, 0, result.length);
        return result;
    }

    private record FrontmatterSplit(String frontmatter, String body, int bodyStartLine) {
    }
}
