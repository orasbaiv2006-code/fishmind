package com.kursova.fishingknowledge.indexing;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.CommandLineRunner;
import org.springframework.core.annotation.Order;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

@Component
@Order(0)
public class EmbeddingSchemaMigrator implements CommandLineRunner {

    private static final Logger log = LoggerFactory.getLogger(EmbeddingSchemaMigrator.class);
    private static final String EXPECTED_VECTOR_TYPE = "vector(768)";

    private final JdbcTemplate jdbcTemplate;

    public EmbeddingSchemaMigrator(JdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = jdbcTemplate;
    }

    @Override
    public void run(String... args) {
        String currentType = currentEmbeddingType();
        if (EXPECTED_VECTOR_TYPE.equals(currentType)) {
            return;
        }

        log.info("Міграція embeddings: знайдено {}, очікується {}. Очищаємо старі chunks і змінюємо pgvector-тип.",
                currentType,
                EXPECTED_VECTOR_TYPE);

        jdbcTemplate.update("DELETE FROM note_links");
        jdbcTemplate.update("UPDATE fishing_reports SET is_indexed = false, indexed_chunk_id = NULL");
        jdbcTemplate.update("DELETE FROM chunks");
        jdbcTemplate.update("DROP INDEX IF EXISTS idx_chunks_embedding");
        jdbcTemplate.update("ALTER TABLE chunks ALTER COLUMN embedding TYPE vector(768)");
        jdbcTemplate.update("""
                CREATE INDEX IF NOT EXISTS idx_chunks_embedding ON chunks
                    USING hnsw (embedding vector_cosine_ops)
                    WITH (m = 16, ef_construction = 200)
                """);
    }

    private String currentEmbeddingType() {
        return jdbcTemplate.queryForObject("""
                SELECT format_type(attribute.atttypid, attribute.atttypmod)
                FROM pg_attribute attribute
                WHERE attribute.attrelid = 'public.chunks'::regclass
                  AND attribute.attname = 'embedding'
                  AND NOT attribute.attisdropped
                """, String.class);
    }
}
