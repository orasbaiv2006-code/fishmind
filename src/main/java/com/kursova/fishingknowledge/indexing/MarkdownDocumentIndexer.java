package com.kursova.fishingknowledge.indexing;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.sql.Array;
import java.sql.PreparedStatement;
import java.util.List;
import java.util.UUID;

@Service
public class MarkdownDocumentIndexer {

    private static final String INSERT_CHUNK_SQL = """
            INSERT INTO chunks (
                repo_id, repo_name, file_path, language, chunk_type,
                start_line, end_line, content, commit_sha, embedding_model,
                embedding, source_kind, doc_id, doc_type, domain, subdomain,
                content_language, difficulty, embedding_priority, tags
            )
            VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, CAST(? AS vector(768)), 'doc', ?, ?, ?, ?, ?, ?, ?, ?)
            RETURNING id
            """;

    private final MarkdownChunker markdownChunker;
    private final EmbeddingService embeddingService;
    private final JdbcTemplate jdbcTemplate;

    public MarkdownDocumentIndexer(
            MarkdownChunker markdownChunker,
            EmbeddingService embeddingService,
            JdbcTemplate jdbcTemplate
    ) {
        this.markdownChunker = markdownChunker;
        this.embeddingService = embeddingService;
        this.jdbcTemplate = jdbcTemplate;
    }

    @Transactional
    public MarkdownIndexingResult indexDocument(
            String repoId,
            String repoName,
            String filePath,
            String commitSha,
            String markdown
    ) {
        ParsedMarkdownDocument document = markdownChunker.parse(markdown);
        List<String> texts = document.chunks().stream()
                .map(ParsedMarkdownChunk::content)
                .toList();
        List<List<Double>> embeddings = embeddingService.embedTexts(texts);

        jdbcTemplate.update("DELETE FROM chunks WHERE repo_id = ? AND file_path = ?", repoId, filePath);

        int linksIndexed = 0;
        UUID firstChunkId = null;
        for (int index = 0; index < document.chunks().size(); index++) {
            ParsedMarkdownChunk chunk = document.chunks().get(index);
            UUID chunkId = insertChunk(
                    repoId,
                    repoName,
                    filePath,
                    commitSha,
                    document.metadata(),
                    chunk,
                    PgVectorFormatter.format(embeddings.get(index))
            );
            if (firstChunkId == null) {
                firstChunkId = chunkId;
            }
            linksIndexed += insertLinks(document.metadata().id(), chunkId, chunk.wikiLinks());
        }

        return new MarkdownIndexingResult(
                document.metadata().id(),
                document.chunks().size(),
                linksIndexed,
                firstChunkId
        );
    }

    private UUID insertChunk(
            String repoId,
            String repoName,
            String filePath,
            String commitSha,
            MarkdownMetadata metadata,
            ParsedMarkdownChunk chunk,
            String embedding
    ) {
        return jdbcTemplate.query(connection -> {
            PreparedStatement statement = connection.prepareStatement(INSERT_CHUNK_SQL);
            statement.setString(1, repoId);
            statement.setString(2, repoName);
            statement.setString(3, filePath);
            statement.setString(4, "markdown");
            statement.setString(5, "doc");
            statement.setInt(6, chunk.startLine());
            statement.setInt(7, chunk.endLine());
            statement.setString(8, chunk.content());
            statement.setString(9, commitSha);
            statement.setString(10, embeddingService.model());
            statement.setString(11, embedding);
            statement.setString(12, metadata.id());
            statement.setString(13, metadata.docType());
            statement.setString(14, metadata.domain());
            statement.setString(15, metadata.subdomain());
            statement.setString(16, metadata.contentLanguage());
            statement.setString(17, metadata.difficulty());
            statement.setString(18, metadata.embeddingPriority());
            Array tags = connection.createArrayOf("text", metadata.tags().toArray(String[]::new));
            statement.setArray(19, tags);
            return statement;
        }, resultSet -> {
            if (resultSet.next()) {
                return resultSet.getObject("id", UUID.class);
            }
            throw new IllegalStateException("PostgreSQL не повернув id нового chunk.");
        });
    }

    private int insertLinks(String srcDocId, UUID chunkId, List<WikiLink> wikiLinks) {
        int inserted = 0;
        for (WikiLink link : wikiLinks) {
            inserted += jdbcTemplate.update("""
                    INSERT INTO note_links (src_doc_id, dst_doc_id, src_chunk_id, alias)
                    VALUES (?, ?, ?, ?)
                    ON CONFLICT DO NOTHING
                    """, srcDocId, link.target(), chunkId, link.alias());
        }
        return inserted;
    }
}
