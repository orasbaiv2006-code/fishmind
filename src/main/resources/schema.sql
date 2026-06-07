CREATE EXTENSION IF NOT EXISTS vector;
CREATE EXTENSION IF NOT EXISTS pg_trgm;
CREATE EXTENSION IF NOT EXISTS pgcrypto;

-- ──────────────────────────────────────────────
-- Основна таблиця фрагментів для коду та нотаток
-- ──────────────────────────────────────────────
CREATE TABLE IF NOT EXISTS chunks (
    id              UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    repo_id         TEXT NOT NULL,
    repo_name       TEXT NOT NULL,
    file_path       TEXT NOT NULL,
    language        TEXT,
    chunk_type      TEXT,
    start_line      INT NOT NULL,
    end_line        INT NOT NULL,
    content         TEXT NOT NULL,
    commit_sha      CHAR(40) NOT NULL,
    embedding_model TEXT NOT NULL,
    embedding       vector(768) NOT NULL,
    indexed_at      TIMESTAMPTZ DEFAULT now(),

    source_kind     TEXT NOT NULL DEFAULT 'code',

    doc_id              TEXT,
    doc_type            TEXT,
    domain              TEXT,
    subdomain           TEXT,
    content_language    TEXT,
    difficulty          TEXT,
    embedding_priority  TEXT NOT NULL DEFAULT 'normal',
    tags                TEXT[],

    CONSTRAINT uq_chunk UNIQUE (repo_id, file_path, start_line, commit_sha),
    CONSTRAINT ck_source_kind CHECK (source_kind IN ('code', 'doc')),
    CONSTRAINT ck_embedding_priority CHECK (embedding_priority IN ('critical', 'high', 'normal', 'low')),
    CONSTRAINT ck_doc_fields CHECK (
        source_kind = 'code'
        OR (source_kind = 'doc' AND doc_id IS NOT NULL AND doc_type IS NOT NULL)
    )
);

ALTER TABLE chunks DROP CONSTRAINT IF EXISTS ck_embedding_priority;
ALTER TABLE chunks ADD CONSTRAINT ck_embedding_priority
    CHECK (embedding_priority IN ('critical', 'high', 'normal', 'low'));

CREATE INDEX IF NOT EXISTS idx_chunks_embedding ON chunks
    USING hnsw (embedding vector_cosine_ops)
    WITH (m = 16, ef_construction = 200);

ALTER TABLE chunks ADD COLUMN IF NOT EXISTS content_tsv tsvector
    GENERATED ALWAYS AS (to_tsvector('simple', content)) STORED;
CREATE INDEX IF NOT EXISTS idx_chunks_fts ON chunks USING gin(content_tsv);

CREATE INDEX IF NOT EXISTS idx_chunks_repo         ON chunks (repo_id);
CREATE INDEX IF NOT EXISTS idx_chunks_path         ON chunks (file_path);
CREATE INDEX IF NOT EXISTS idx_chunks_lang         ON chunks (language);
CREATE INDEX IF NOT EXISTS idx_chunks_type         ON chunks (chunk_type);
CREATE INDEX IF NOT EXISTS idx_chunks_indexed      ON chunks (indexed_at);
CREATE INDEX IF NOT EXISTS idx_chunks_source_kind  ON chunks (source_kind);
CREATE INDEX IF NOT EXISTS idx_chunks_doc_type     ON chunks (doc_type) WHERE source_kind = 'doc';
CREATE INDEX IF NOT EXISTS idx_chunks_domain       ON chunks (domain) WHERE source_kind = 'doc';
CREATE INDEX IF NOT EXISTS idx_chunks_doc_id       ON chunks (doc_id) WHERE source_kind = 'doc';
CREATE INDEX IF NOT EXISTS idx_chunks_tags         ON chunks USING gin(tags);

-- ──────────────────────────────────────────────
-- Граф wiki-посилань між нотатками
-- ──────────────────────────────────────────────
CREATE TABLE IF NOT EXISTS note_links (
    src_doc_id   TEXT NOT NULL,
    dst_doc_id   TEXT NOT NULL,
    src_chunk_id UUID REFERENCES chunks(id) ON DELETE CASCADE,
    alias        TEXT,
    PRIMARY KEY (src_doc_id, dst_doc_id, src_chunk_id)
);
CREATE INDEX IF NOT EXISTS idx_note_links_dst ON note_links (dst_doc_id);
CREATE INDEX IF NOT EXISTS idx_note_links_src ON note_links (src_doc_id);

-- ──────────────────────────────────────────────
-- Стан індексації репозиторіїв
-- ──────────────────────────────────────────────
CREATE TABLE IF NOT EXISTS indexer_state (
    repo_id         TEXT PRIMARY KEY,
    repo_name       TEXT NOT NULL,
    last_commit_sha CHAR(40) NOT NULL,
    last_indexed_at TIMESTAMPTZ DEFAULT now(),
    chunk_count     INT DEFAULT 0,
    status          TEXT DEFAULT 'ok'
);

-- ──────────────────────────────────────────────
-- Черга завдань індексатора
-- ──────────────────────────────────────────────
CREATE TABLE IF NOT EXISTS indexer_jobs (
    id              BIGSERIAL PRIMARY KEY,
    project_id      TEXT NOT NULL,
    ref             TEXT NOT NULL,
    before_sha      CHAR(40),
    after_sha       CHAR(40) NOT NULL,
    changed_paths   JSONB,
    status          TEXT DEFAULT 'pending',
    attempts        INT DEFAULT 0,
    created_at      TIMESTAMPTZ DEFAULT now(),
    started_at      TIMESTAMPTZ,
    completed_at    TIMESTAMPTZ,
    error_message   TEXT,

    CONSTRAINT uq_job UNIQUE (project_id, after_sha)
);

CREATE INDEX IF NOT EXISTS idx_jobs_status ON indexer_jobs (status) WHERE status IN ('pending', 'error');

-- ──────────────────────────────────────────────
-- Бізнес-таблиці сайту для рибалок
-- ──────────────────────────────────────────────
CREATE TABLE IF NOT EXISTS users (
    id            UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    username      TEXT NOT NULL UNIQUE,
    email         TEXT NOT NULL UNIQUE,
    display_name  TEXT NOT NULL,
    password_hash TEXT,
    role          TEXT NOT NULL DEFAULT 'USER',
    created_at    TIMESTAMPTZ DEFAULT now(),
    updated_at    TIMESTAMPTZ DEFAULT now()
);

CREATE TABLE IF NOT EXISTS fishing_spots (
    id           UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    name         TEXT NOT NULL,
    region       TEXT NOT NULL,
    latitude     NUMERIC(10, 7) NOT NULL,
    longitude    NUMERIC(10, 7) NOT NULL,
    description  TEXT NOT NULL,
    fish_species TEXT[] DEFAULT ARRAY[]::TEXT[],
    created_by   UUID REFERENCES users(id) ON DELETE SET NULL,
    created_at   TIMESTAMPTZ DEFAULT now(),
    updated_at   TIMESTAMPTZ DEFAULT now()
);

CREATE INDEX IF NOT EXISTS idx_fishing_spots_region ON fishing_spots (region);
CREATE INDEX IF NOT EXISTS idx_fishing_spots_species ON fishing_spots USING gin(fish_species);

CREATE TABLE IF NOT EXISTS fishing_reports (
    id               UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    user_id          UUID REFERENCES users(id) ON DELETE SET NULL,
    spot_id          UUID REFERENCES fishing_spots(id) ON DELETE SET NULL,
    title            TEXT NOT NULL,
    content          TEXT NOT NULL,
    fish_species     TEXT[] DEFAULT ARRAY[]::TEXT[],
    catch_date       DATE,
    weather          TEXT,
    rating           INT CHECK (rating IS NULL OR rating BETWEEN 1 AND 5),
    is_indexed       BOOLEAN NOT NULL DEFAULT false,
    indexed_chunk_id UUID REFERENCES chunks(id) ON DELETE SET NULL,
    created_at       TIMESTAMPTZ DEFAULT now(),
    updated_at       TIMESTAMPTZ DEFAULT now()
);

CREATE INDEX IF NOT EXISTS idx_fishing_reports_spot ON fishing_reports (spot_id);
CREATE INDEX IF NOT EXISTS idx_fishing_reports_user ON fishing_reports (user_id);
CREATE INDEX IF NOT EXISTS idx_fishing_reports_date ON fishing_reports (catch_date);
CREATE INDEX IF NOT EXISTS idx_fishing_reports_species ON fishing_reports USING gin(fish_species);
