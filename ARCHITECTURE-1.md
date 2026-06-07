# Engineering Knowledge Layer — Architecture Documentation

> **Status:** MVP Design  
> **Last updated:** 2026-05-11  
> **Principle:** Git repositories are the sole source of truth — **two classes**: code repositories and a domain-doc repository. AI context is always derived from these repos. No standalone knowledge base. Everything is deterministic, versioned, and incremental.

---

## Table of Contents

- [1. System Overview](#1-system-overview)
- [2. System Diagram](#2-system-diagram)
- [3. Component Specifications](#3-component-specifications)
  - [3.1 Webhook Receiver & Durable Queue](#31-webhook-receiver--durable-queue)
  - [3.2 Indexer Service](#32-indexer-service)
  - [3.3 PostgreSQL + pgvector Storage](#33-postgresql--pgvector-storage)
  - [3.4 MCP Retrieval Service](#34-mcp-retrieval-service)
  - [3.5 Admin / Debug UI](#35-admin--debug-ui)
- [4. Data Flow](#4-data-flow)
- [5. Project Plan](#5-project-plan)
  - [Phase 0 — Domain Corpus Bootstrap](#phase-0--domain-corpus-bootstrap-week-0)
- [6. Operational Runbook](#6-operational-runbook)
- [7. Risks & Mitigations](#7-risks--mitigations)
- [8. Explicit Non-Goals (MVP)](#8-explicit-non-goals-mvp)
- [9. Decision Log](#9-decision-log)

---

## 1. System Overview

### What This Is

An **engineering knowledge layer** for AI-assisted software development. It transforms two classes of GitLab repositories — **code repos** and a **domain-doc repo** — into a searchable, embedding-indexed knowledge store that AI agents can query through a thin MCP retrieval service.

**Source classes:**

| Class | Content | Chunking | Metadata source |
|---|---|---|---|
| **Code repos** | Application source code | Tree-sitter per language | File path + language detection |
| **Doc repo** | Human-curated domain notes (concepts, patterns, tech, systems, projects) | Markdown headings + frontmatter | YAML frontmatter (`type`, `domain`, `tags`, `difficulty`, `embedding_priority`) |

The doc repo is **bootstrap-critical**: without a curated seed corpus, vector retrieval on day 1 returns noise for domain questions ("what is a VPC", "how do we apply CQRS here"). See [DOC-REPO-SPEC.md](./DOC-REPO-SPEC.md) for the doc repo's structure, template, and linting rules.

### What This Is NOT

- Not an end-to-end RAG application — this is the retrieval layer only; generation/orchestration is the agent's job
- Not an AI assistant platform
- Not an autonomous agent framework

### Core Pipeline

```
Code repos     ┐
               ├─→ Webhooks → Durable Queue → Indexer Service → Postgres + pgvector → MCP Retrieval Service → AI Agents
Doc repo       ┘
```

### Key Design Decisions

| Decision | Rationale |
|---|---|
| **Git as sole source of truth** | No drift, no sync, no stale standalone knowledge base |
| **Indexer is ingestion-only** | Clear separation of write-path concerns |
| **MCP is retrieval-only** | No orchestration, no reasoning, no reranking — agents decide |
| **Structural filtering first, semantic ranking second** | Eliminates wrong-context results before vector search |
| **Retrieval is explainable and deterministic** | Same query + filters = same results; raw scores always returned |
| **Postgres + pgvector over dedicated vector DB** | Unified ops, co-located metadata + embeddings, transactional consistency |

---

## 2. System Diagram

```mermaid
flowchart TB
    subgraph GitLab["GitLab (Sources of Truth)"]
        coderepos["Code Repositories"]
        docrepo["Doc Repository<br/>(curated domain notes)"]
        webhooks["Webhooks<br/>(push, merge, tag)"]
    end

    subgraph Ingestion["Ingestion Pipeline"]
        queue["Durable Queue<br/>(SQS / Postgres Job Table)"]
        indexer["Indexer Service<br/>(code + markdown chunkers)"]
        embedder["Embedding Client<br/>(OpenAI / local model)"]
    end

    subgraph Storage["Storage Layer"]
        pg["PostgreSQL"]
        pgv["pgvector HNSW index"]
        fts["tsvector full-text index"]
        meta["Chunk Metadata"]
        notelinks["note_links graph"]
    end

    subgraph Retrieval["Retrieval Layer"]
        mcp["MCP Retrieval Service"]
    end

    subgraph Consumers["Consumers"]
        agents["AI Agents / IDE Plugins"]
        debug["Admin / Debug UI"]
    end

    coderepos -->|"code changes"| webhooks
    docrepo -->|"doc changes"| webhooks
    webhooks -->|"HTTP POST"| queue
    queue -->|"dequeue"| indexer
    indexer -->|"chunks"| embedder
    embedder -->|"vectors"| indexer
    indexer -->|"upsert"| pg
    pg --- pgv
    pg --- fts
    pg --- meta
    pg --- notelinks
    mcp -->|"query"| pg
    agents -->|"search request"| mcp
    mcp -->|"ranked results + metadata"| agents
    debug -->|"read-only"| pg
```

### ASCII Fallback

```
┌──────────────────────────────────────────────────────────────────┐
│                    GitLab (Sources of Truth)                     │
│  ┌────────────┐    ┌────────────┐    ┌───────────────────────┐   │
│  │ Code repos │───▶│            │    │                       │   │
│  └────────────┘    │  Webhooks  │───▶│   HTTP POST → queue   │   │
│  ┌────────────┐    │            │    │                       │   │
│  │  Doc repo  │───▶│            │    │                       │   │
│  └────────────┘    └────────────┘    └───────────┬───────────┘   │
└──────────────────────────────────────────────────┼───────────────┘
                                                   ▼
┌──────────────────────────────────────────────────────────────────┐
│                      Ingestion Pipeline                          │
│  ┌─────────────────┐    ┌──────────────┐    ┌────────────────┐   │
│  │  Durable Queue  │───▶│   Indexer    │───▶│ Embedding API  │   │
│  │ (SQS/PG jobs)   │    │  (code +md)  │◀───│ (OpenAI/local) │   │
│  └─────────────────┘    └──────┬───────┘    └────────────────┘   │
└─────────────────────────────────┼────────────────────────────────┘
                                  │ upsert
                                  ▼
┌──────────────────────────────────────────────────────────────────┐
│                   PostgreSQL + pgvector                          │
│  ┌──────────────┐  ┌──────────────┐  ┌─────────────────────┐     │
│  │ pgvector idx │  │ tsvector idx │  │ Chunk Metadata      │     │
│  │ (HNSW)       │  │ ('simple')   │  │ +source_kind,doc_*  │     │
│  └──────────────┘  └──────────────┘  └─────────────────────┘     │
│  ┌──────────────────────────────────────────────────────────┐    │
│  │ note_links (wiki-link graph: src_doc_id → dst_doc_id)    │    │
│  └──────────────────────────────────────────────────────────┘    │
└────────────────────────────┬─────────────────────────────────────┘
                             │ query
                             ▼
┌──────────────────────────────────────────────────────────────────┐
│                  MCP Retrieval Service                           │
│            (hybrid search, metadata filtering)                   │
└────────────────────────────┬─────────────────────────────────────┘
                             │ ranked results + scores
                             ▼
┌──────────────────────────────────────────────────────────────────┐
│                        Consumers                                 │
│  ┌──────────────────┐           ┌────────────────────┐           │
│  │ AI Agents / IDE  │           │ Admin / Debug UI   │           │
│  └──────────────────┘           └────────────────────┘           │
└──────────────────────────────────────────────────────────────────┘
```

---

## 3. Component Specifications

### 3.1 Webhook Receiver & Durable Queue

| Aspect | Detail |
|---|---|
| **Trigger events** | `push`, `merge_request` (merged), `tag_push` |
| **Durability** | Events persisted before acknowledgment. Options: SQS, RabbitMQ, or `indexer_jobs` Postgres table |
| **Payload** | Project ID, ref, before/after SHA, changed file paths |
| **Retry policy** | Exponential backoff, 3 retries, then dead-letter |
| **Idempotency** | Deduplicate by `(project_id, after_sha)` — reprocessing a commit is safe |
| **Response** | `202 Accepted` immediately; processing is async |

**Why a queue?** GitLab webhooks have a 10s timeout and limited retries. A lightweight receiver that enqueues and returns `202 Accepted` decouples availability from processing speed.

**Job table schema (if using Postgres-backed queue):**

```sql
CREATE TABLE indexer_jobs (
    id              BIGSERIAL PRIMARY KEY,
    project_id      TEXT NOT NULL,
    ref             TEXT NOT NULL,
    before_sha      CHAR(40),
    after_sha       CHAR(40) NOT NULL,
    changed_paths   JSONB,
    status          TEXT DEFAULT 'pending',   -- pending | processing | done | error | dead
    attempts        INT DEFAULT 0,
    created_at      TIMESTAMPTZ DEFAULT now(),
    started_at      TIMESTAMPTZ,
    completed_at    TIMESTAMPTZ,
    error_message   TEXT,
    
    CONSTRAINT uq_job UNIQUE (project_id, after_sha)
);

CREATE INDEX idx_jobs_status ON indexer_jobs (status) WHERE status IN ('pending', 'error');
```

---

### 3.2 Indexer Service

**Responsibilities:**

1. Dequeue jobs from the durable queue
2. Fetch diff from GitLab API (`GET /projects/:id/repository/compare?from=:before&to=:after`)
3. Determine affected files; apply skip list
4. Dispatch to chunker based on `source_kind` (see below)
5. For each changed file: fetch full content → chunk → embed → upsert
6. For deleted files: remove associated chunks (and dependent `note_links` rows for doc files)
7. Update `indexer_state` with last processed commit
8. Mark job as done or error

#### Source Kinds: Code vs Doc

The indexer routes jobs to one of two chunker pipelines based on the repository's `source_kind` (set per-repo in `indexer_state`):

| `source_kind` | Pipeline |
|---|---|
| `code` | Tree-sitter per language → function/class/block boundaries (see Code Chunking below) |
| `doc` | Markdown pipeline: YAML frontmatter parser → Obsidian preprocessor → heading-splitter → wiki-link extractor (see Doc Chunking below) |

The two pipelines write into the same `chunks` table but populate different columns: code chunks have `language` and `chunk_type ∈ {function, class, doc, config, block}`; doc chunks have `doc_id`, `doc_type`, `domain`, `subdomain`, `content_language`, `difficulty`, `embedding_priority`, `tags` from frontmatter.

#### Code Chunking Strategy

This is the **single most important quality lever** in the system. Bad chunks = bad retrieval regardless of how good the vector search is.

| Layer | Approach |
|---|---|
| **Boundary detection** | Tree-sitter per language — split at function/class/block boundaries. Fallback to line-based for unsupported languages |
| **Chunk size** | Target 200–500 tokens. Allow overflow up to 1000 tokens for large functions rather than splitting mid-function |
| **Overlap** | 2–3 lines from preceding chunk for continuity |
| **Metadata per chunk** | `repo_id`, `file_path`, `language`, `commit_sha`, `chunk_type`, `start_line`, `end_line`, `indexed_at` |

**Chunk types:**

| Type | Description | Example |
|---|---|---|
| `function` | Function/method body | Java method, Python function |
| `class` | Class declaration + field-level code | Class without method bodies |
| `doc` | Documentation block | README section, Javadoc, docstring |
| `config` | Configuration file | YAML, properties, Dockerfile |
| `block` | Fallback for unstructured code | Line-based chunk |

**Tree-sitter language support (MVP):**

| Language | Node types for splitting |
|---|---|
| Java | `method_declaration`, `class_declaration`, `interface_declaration` |
| Python | `function_definition`, `class_definition` |
| TypeScript/JS | `function_declaration`, `arrow_function`, `class_declaration` |
| Go | `function_declaration`, `method_declaration`, `type_declaration` |
| Fallback | Fixed 300-token windows with 50-token overlap |

#### Doc Chunking Strategy

Markdown files in the doc repo are processed by a dedicated pipeline. Each step is deterministic and idempotent.

| Step | Operation |
|---|---|
| **1. Frontmatter parse** | Extract YAML frontmatter into typed fields: `id`, `type`, `domain`, `subdomain`, `language`, `tags`, `difficulty`, `embedding_priority`, `chunk_strategy`, `version`. Validate against schema (`90_META/schemas/frontmatter.schema.json`); reject file on schema violation. |
| **2. Obsidian preprocess** | Expand `![[embed]]` references inline (with depth limit 2 to prevent cycles). Normalize callouts `> [!note] Title\n> body` into plain blockquotes. Strip `%% comments %%`. |
| **3. Wiki-link extract** | Find all `[[target]]` and `[[target\|alias]]` patterns. Resolve `target` to `dst_doc_id` (preferring frontmatter `id` match; fallback to filename match). Collect (src_doc_id, dst_doc_id) pairs; strip the syntax from chunk text or keep as `[target]` plain reference. |
| **4. Heading split** | Tree-sitter-markdown over preprocessed content. Default `chunk_strategy: headings` splits at `##` (H2) boundaries; H1 becomes the first chunk's lead. Allow override via frontmatter `chunk_strategy: paragraph` for short notes. |
| **5. Chunk emit** | Each chunk inherits all frontmatter fields. `chunk_type = doc`. `start_line`/`end_line` refer to source markdown. `embedding_priority` is stored per-chunk for use in MCP scoring. |

**Wiki-link persistence:** After all chunks for a doc are written, the indexer replaces the doc's rows in `note_links` (delete-then-insert) inside the same transaction as chunk upsert, keeping the graph consistent.

**Doc repo skip rules** (in addition to general skip list below):

```yaml
doc_repo_specific:
  directories:
    - "00_INBOX/"          # drafts; promote out of INBOX to index
    - "_assets/"           # images, diagrams — binary
    - "90_META/templates/" # boilerplate, not content
    - "90_META/schemas/"   # JSON schemas, not content
    - ".obsidian/"         # vault config
```

See [DOC-REPO-SPEC.md §8](./DOC-REPO-SPEC.md) for the authoritative "what gets indexed" table.

**Skip list (files excluded from indexing):**

```yaml
patterns:
  - "*.min.js"
  - "*.min.css"
  - "*.pb.go"
  - "*_generated.*"
  - "*.pyc"
  - "*.class"
  
directories:
  - "vendor/"
  - "node_modules/"
  - ".git/"
  - "dist/"
  - "build/"
  - "__pycache__/"

binaries:
  - "*.png"
  - "*.jpg"
  - "*.jpeg"
  - "*.gif"
  - "*.zip"
  - "*.tar.gz"
  - "*.pdf"
  - "*.woff"
  - "*.woff2"
  
lock_files:
  - "package-lock.json"
  - "yarn.lock"
  - "Gemfile.lock"
  - "poetry.lock"
  - "go.sum"
```

#### Embedding Generation

| Aspect | Detail |
|---|---|
| **Model (MVP)** | `text-embedding-3-small` (1536 dimensions) — good cost/quality ratio |
| **Stored with chunk** | `embedding_model` field — enables re-indexing on model change |
| **Rate limiting** | Token bucket, max 3000 RPM (OpenAI Tier 1). Backpressure on queue when limit hit |
| **Batching** | Up to 20 chunks per API call to reduce overhead |
| **Error handling** | Retry transient failures 3x with exponential backoff; permanent failures mark job as error |
| **Cost estimate** | ~$0.02 per 1M tokens → ~$0.10 per 10K chunks |

---

### 3.3 PostgreSQL + pgvector Storage

#### Why pgvector Over a Dedicated Vector DB

| pgvector | Dedicated Vector DB (Qdrant, Pinecone, etc.) |
|---|---|
| ✅ Single database for metadata + vectors | ❌ Separate system to operate |
| ✅ Transactional consistency (chunks + metadata in one tx) | ❌ Eventual consistency between stores |
| ✅ Familiar ops (backup, monitoring, tooling) | ❌ New operational surface |
| ✅ SQL for debugging and ad-hoc queries | ❌ Custom query languages |
| ⚠️ Scaling ceiling ~5-10M vectors | ✅ Built for billions of vectors |
| ⚠️ HNSW rebuild on large updates | ✅ Optimized for streaming updates |

**Escape hatch:** MCP retrieval service abstracts the storage backend. Swapping pgvector for Qdrant is a backend change behind the same API contract.

#### Schema

```sql
CREATE EXTENSION IF NOT EXISTS vector;
CREATE EXTENSION IF NOT EXISTS pg_trgm;

-- ──────────────────────────────────────────────
-- Core chunk table
-- ──────────────────────────────────────────────
CREATE TABLE chunks (
    id              UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    repo_id         TEXT NOT NULL,
    repo_name       TEXT NOT NULL,
    file_path       TEXT NOT NULL,
    language        TEXT,                            -- programming language (code) or null (doc)
    chunk_type      TEXT,                            -- function | class | doc | config | block
    start_line      INT NOT NULL,
    end_line        INT NOT NULL,
    content         TEXT NOT NULL,
    commit_sha      CHAR(40) NOT NULL,
    embedding_model TEXT NOT NULL,                   -- e.g. 'text-embedding-3-small'
    embedding       vector(1536) NOT NULL,
    indexed_at      TIMESTAMPTZ DEFAULT now(),

    -- ── Source classification ──
    source_kind     TEXT NOT NULL DEFAULT 'code',    -- 'code' | 'doc'

    -- ── Doc-specific fields (NULL for code chunks) ──
    doc_id              TEXT,                        -- frontmatter id, unique per doc
    doc_type            TEXT,                        -- concept | pattern | tech | system | project
    domain              TEXT,                        -- math | ai | aws | cs | systems | cloud | kubernetes | networking
    subdomain           TEXT,
    content_language    TEXT,                        -- 'en' | 'uk' | 'mixed'
    difficulty          TEXT,                        -- beginner | intermediate | advanced
    embedding_priority  TEXT NOT NULL DEFAULT 'normal',  -- high | normal | low
    tags                TEXT[],

    CONSTRAINT uq_chunk UNIQUE (repo_id, file_path, start_line, commit_sha),
    CONSTRAINT ck_source_kind CHECK (source_kind IN ('code', 'doc')),
    CONSTRAINT ck_embedding_priority CHECK (embedding_priority IN ('high', 'normal', 'low')),
    CONSTRAINT ck_doc_fields CHECK (
        source_kind = 'code'
        OR (source_kind = 'doc' AND doc_id IS NOT NULL AND doc_type IS NOT NULL)
    )
);

-- HNSW vector index (cosine similarity)
CREATE INDEX idx_chunks_embedding ON chunks 
    USING hnsw (embedding vector_cosine_ops)
    WITH (m = 16, ef_construction = 200);

-- Full-text search index
-- Using 'simple' (no stemming): works for code identifiers (getUser, handle_error)
-- AND for Ukrainian content in doc repo. English stemming would break both.
ALTER TABLE chunks ADD COLUMN content_tsv tsvector
    GENERATED ALWAYS AS (to_tsvector('simple', content)) STORED;
CREATE INDEX idx_chunks_fts ON chunks USING gin(content_tsv);

-- Structural filtering indexes
CREATE INDEX idx_chunks_repo         ON chunks (repo_id);
CREATE INDEX idx_chunks_path         ON chunks (file_path);
CREATE INDEX idx_chunks_lang         ON chunks (language);
CREATE INDEX idx_chunks_type         ON chunks (chunk_type);
CREATE INDEX idx_chunks_indexed      ON chunks (indexed_at);
CREATE INDEX idx_chunks_source_kind  ON chunks (source_kind);
CREATE INDEX idx_chunks_doc_type     ON chunks (doc_type) WHERE source_kind = 'doc';
CREATE INDEX idx_chunks_domain       ON chunks (domain) WHERE source_kind = 'doc';
CREATE INDEX idx_chunks_doc_id       ON chunks (doc_id) WHERE source_kind = 'doc';
CREATE INDEX idx_chunks_tags         ON chunks USING gin(tags);

-- ──────────────────────────────────────────────
-- Wiki-link graph (doc repo only)
-- ──────────────────────────────────────────────
-- Captures [[target]] references between domain notes. Used for:
--   1. Graph expansion at retrieval time (MCP expand_links option)
--   2. Lint-time validation (target must exist)
--   3. Ground-truth signal for retrieval-quality tuning
CREATE TABLE note_links (
    src_doc_id   TEXT NOT NULL,
    dst_doc_id   TEXT NOT NULL,
    src_chunk_id UUID REFERENCES chunks(id) ON DELETE CASCADE,
    alias        TEXT,                                -- '[[target|alias]]' display text
    PRIMARY KEY (src_doc_id, dst_doc_id, src_chunk_id)
);
CREATE INDEX idx_note_links_dst ON note_links (dst_doc_id);
CREATE INDEX idx_note_links_src ON note_links (src_doc_id);

-- ──────────────────────────────────────────────
-- Indexer state tracking
-- ──────────────────────────────────────────────
CREATE TABLE indexer_state (
    repo_id         TEXT PRIMARY KEY,
    repo_name       TEXT NOT NULL,
    last_commit_sha CHAR(40) NOT NULL,
    last_indexed_at TIMESTAMPTZ DEFAULT now(),
    chunk_count     INT DEFAULT 0,
    status          TEXT DEFAULT 'ok'        -- ok | error | reindexing
);
```

#### Maintenance Notes

- **Vacuuming:** Schedule `VACUUM (VERBOSE) chunks` — heavy churn from code changes causes table bloat
- **Index monitoring:** Track `pg_relation_size('idx_chunks_embedding')` — HNSW indexes grow with data
- **Partitioning:** Consider partitioning by `repo_id` if any single repo exceeds ~2M chunks
- **Backup:** Standard `pg_dump` covers everything (metadata + vectors in one backup)

---

### 3.4 MCP Retrieval Service

#### Design Principles

- **Stateless** — no session, no memory, no conversation context
- **Deterministic** — same query + filters = same results (modulo index updates)
- **Transparent** — all scores and filter metadata returned to caller
- **No orchestration** — agents decide what to do with results
- **No reranking** — raw scores only; no LLM post-processing

#### API Contract

**Request:**

```http
POST /search
Content-Type: application/json

{
  "query": "authentication middleware error handling",
  "filters": {
    "repos": ["backend-api", "auth-service"],
    "paths": ["src/main/**"],
    "languages": ["java", "python"],
    "chunk_types": ["function", "doc"],
    "source_kinds": ["code", "doc"],
    "doc_types": ["concept", "pattern"],
    "domains": ["aws", "systems"],
    "tags": ["security"],
    "content_languages": ["en", "uk"],
    "embedding_model": "text-embedding-3-small"
  },
  "limit": 20,
  "strategy": "hybrid",
  "expand_links": false
}
```

| Field | Type | Required | Description |
|---|---|---|---|
| `query` | string | ✅ | Natural language or code snippet |
| `filters.repos` | string[] | ❌ | Filter by repository name/ID |
| `filters.paths` | string[] | ❌ | Glob patterns for file paths |
| `filters.languages` | string[] | ❌ | Programming language filter (code) |
| `filters.chunk_types` | string[] | ❌ | Chunk type filter |
| `filters.source_kinds` | string[] | ❌ | `code` and/or `doc`. Default: both |
| `filters.doc_types` | string[] | ❌ | Doc-only: `concept`, `pattern`, `tech`, `system`, `project` |
| `filters.domains` | string[] | ❌ | Doc-only: domain filter |
| `filters.tags` | string[] | ❌ | Doc-only: any-match against `tags` array |
| `filters.content_languages` | string[] | ❌ | Doc-only: `en`, `uk`, `mixed` |
| `filters.embedding_model` | string | ❌ | **Strongly recommended** — restricts to one embedding-model generation; mixing models in ANN is invalid. MCP applies the active default if omitted |
| `limit` | int | ❌ | Max results (default: 20, max: 100) |
| `strategy` | string | ❌ | `"vector"` \| `"fulltext"` \| `"hybrid"` (default) |
| `expand_links` | bool | ❌ | Doc-only: for top-K results, fetch one chunk from each linked `dst_doc_id` via `note_links`. Adds up to K extra results marked `via: "link"` |

**Response:**

```json
{
  "results": [
    {
      "chunk_id": "550e8400-e29b-41d4-a716-446655440000",
      "repo": "backend-api",
      "file_path": "src/main/java/com/app/auth/AuthMiddleware.java",
      "start_line": 45,
      "end_line": 82,
      "content": "public void handleAuthError(HttpServletRequest req, ...) { ... }",
      "source_kind": "code",
      "chunk_type": "function",
      "language": "java",
      "commit_sha": "abc123def456...",
      "indexed_age_seconds": 3600,
      "via": "search",
      "scores": {
        "vector": 0.87,
        "fulltext": 12.4,
        "vector_norm": 0.87,
        "fulltext_norm": 0.62,
        "base": 0.795,
        "priority_multiplier": 1.0,
        "combined": 0.795
      }
    },
    {
      "chunk_id": "660e8400-e29b-41d4-a716-446655440000",
      "repo": "doc-repo",
      "file_path": "20_PATTERNS/cqrs.md",
      "start_line": 12,
      "end_line": 48,
      "content": "## How It Works\nCQRS separates write and read models...",
      "source_kind": "doc",
      "doc_id": "patterns-cqrs",
      "doc_type": "pattern",
      "domain": "systems",
      "tags": ["architecture", "ddd"],
      "content_language": "en",
      "embedding_priority": "high",
      "indexed_age_seconds": 7200,
      "via": "search",
      "scores": {
        "vector": 0.81,
        "fulltext": 9.2,
        "vector_norm": 0.81,
        "fulltext_norm": 0.46,
        "base": 0.705,
        "priority_multiplier": 1.2,
        "combined": 0.846
      }
    }
  ],
  "metadata": {
    "total_candidates": 15000,
    "after_structural_filter": 230,
    "strategy_used": "hybrid",
    "scoring": {
      "alpha": 0.7,
      "beta": 0.3,
      "priority_weights": {"high": 1.2, "normal": 1.0, "low": 0.8}
    },
    "query_time_ms": 45
  }
}
```

#### Retrieval Pipeline (executed in order)

```
1. STRUCTURAL FILTERING      → SQL WHERE on repo, path, language, chunk_type,
                               source_kind, doc_type, domain, tags, embedding_model
                               Narrows from N chunks to filtered subset

2. VECTOR SEARCH (ANN)       → pgvector cosine similarity on filtered subset
                               Returns top-K by vector distance

3. FULL-TEXT BOOST (hybrid)  → ts_rank on keyword match (tsvector 'simple')
                               Boosts exact symbol/term matches

4. SCORE COMBINATION         → Explicit formula (see below)

5. GRAPH EXPANSION (opt.)    → If expand_links=true, fetch top chunk from each
                               dst_doc_id linked by top-K via note_links
                               (marked via: "link_from:<src_doc_id>")

6. RETURN                    → Ranked results + raw component scores + metadata
                               indexed_age_seconds = now() - indexed_at
```

#### Scoring Formula

The combined score is **deterministic and explicit** — no LLM, no hidden tuning:

```
vector_norm   = vector_similarity        # already in [0,1] from cosine
fulltext_norm = min(fulltext / 20.0, 1)  # ts_rank scaled to [0,1]; cap at 20

base = α * vector_norm + β * fulltext_norm
       where α = 0.7, β = 0.3 (hybrid)
       α = 1.0, β = 0   (strategy=vector)
       α = 0,   β = 1.0 (strategy=fulltext)

priority_multiplier = { high: 1.2, normal: 1.0, low: 0.8 }
                      (only applies to doc chunks; 1.0 for code)

combined = base * priority_multiplier
```

All seven raw and intermediate scores (`vector`, `fulltext`, `vector_norm`, `fulltext_norm`, `base`, `priority_multiplier`, `combined`) are returned per result. Tunable weights (α, β, priority multipliers) are exposed in `metadata.scoring` so callers know exactly how ranking was produced.

**Staleness:** `indexed_age_seconds = now() - chunk.indexed_at`. This is a local property of the index (no GitLab round-trip needed). Drift between HEAD and indexed state is observable via `indexer_state.last_commit_sha` vs repo HEAD in the Admin UI; per-result HEAD comparison is out of scope for query path.

#### Health Endpoint

```http
GET /health

{
  "status": "ok",
  "indexed_repos": 12,
  "total_chunks": 145230,
  "oldest_index_age_seconds": 300,
  "pg_connection": "ok"
}
```

---

### 3.5 Admin / Debug UI

MVP-minimal. Read-only dashboard for operational visibility.

**Views:**

| View | Content |
|---|---|
| **Repo Index Status** | All repos, last commit SHA, last indexed timestamp, chunk count, status |
| **Indexing Errors** | Recent failures with error messages, job ID, timestamp |
| **Chunk Explorer** | Browse chunks by repo/file/type — see content and metadata |
| **Search Tester** | Enter a query + filters, see raw results with scores |
| **System Metrics** | Queue depth, indexing lag, chunk count trend |

**Implementation:** Server-rendered (Jinja/Thymeleaf) or simple React app. Even a CLI tool is acceptable for MVP. The goal is **operational visibility**, not a product UI.

---

## 4. Data Flow

### 4.1 Code Push → Indexed Chunks

```
Developer pushes code
    │
    ▼
GitLab fires webhook (push event)
    │
    ▼
Webhook Receiver validates payload
    │  Extracts: project_id, before_sha, after_sha, changed_paths
    │  Deduplicates: UNIQUE(project_id, after_sha)
    ▼
Durable Queue stores job → returns 202 to GitLab
    │
    ▼
Indexer dequeues job
    │  Fetches diff via GitLab API
    │  Identifies changed files
    │  Applies skip list
    ▼
For each changed file:
    │  Fetch full file content
    │  Parse with tree-sitter (or fallback to line-based)
    │  Split into chunks with metadata
    │  Generate embeddings (batched, rate-limited)
    ▼
Postgres transaction:
    │  DELETE old chunks for changed files
    │  INSERT new chunks with embeddings
    │  UPDATE indexer_state (last_commit_sha, chunk_count)
    ▼
Job marked as 'done'
```

### 4.2 Agent Query → Results

```
AI Agent sends search request
    │  query + filters + strategy
    ▼
MCP Retrieval Service
    │
    ├─ 1. Structural filter (SQL WHERE)
    │     repo_id IN (...) AND language IN (...) AND file_path LIKE ...
    │
    ├─ 2. Vector search (pgvector ANN)
    │     ORDER BY embedding <=> query_embedding LIMIT K
    │
    ├─ 3. Full-text boost (if hybrid)
    │     ts_rank(content_tsv, plainto_tsquery(query))
    │
    └─ 4. Combine scores, calculate staleness
          │
          ▼
    Return ranked results + raw scores + metadata
```

---

## 5. Project Plan

### Phase 0 — Domain Corpus Bootstrap (Week 0)

The doc repo must exist with a meaningful seed corpus **before** the indexer is meaningfully useful. Phase 0 is a **human curation phase**, not an engineering phase — but it gates the value of every later phase. Note: this phase does **not block engineering** of Phase 1 in parallel; it only blocks the moment when retrieval becomes useful.

| # | Task | Deliverable | Done |
|---|---|---|---|
| 0.1 | Doc repo skeleton | Folder tree per DOC-REPO-SPEC.md: `_assets/`, `00_INBOX/`, `10_CONCEPTS/{math,ai,cs,aws,systems}/`, `20_PATTERNS/`, `30_TECH/{aws,kubernetes,cloud,networking}/`, `40_SYSTEMS/`, `50_PROJECTS/`, `90_META/{templates,schemas}/`. README + `.gitignore` | ☐ |
| 0.2 | Note template & frontmatter schema | `90_META/templates/note.md` + JSON Schema `90_META/schemas/frontmatter.schema.json` (validates `id`, `type`, `domain`, `language`, `embedding_priority`, etc.) | ☐ |
| 0.3 | Linter (strict + loose) | Pre-commit hook + CI job: validates frontmatter against schema, enforces unique `id`, resolves `[[link]]` targets, file naming `<id>.md`. See DOC-REPO-SPEC.md §5 | ☐ |
| 0.4 | Seed content (≥20 notes) | Minimum: all of `90_META/` populated; ≥3 notes each in `10_CONCEPTS/`, `20_PATTERNS/`, `30_TECH/`. Cover high-priority domain knowledge the team would lose without writing down | ☐ |
| 0.5 | Obsidian vault setup | `.obsidian/` minimal config: templates folder points to `90_META/templates/`, graph view enabled, plugins list documented | ☐ |

**Bootstrap is not a gate for indexing.** As soon as the first note is merged, the indexer (once Phase 1+ are running) picks it up incrementally. The "≥20 notes" target is a quality threshold for *agents producing useful results*, not a technical gate.

### Phase 1 — Foundation (Weeks 1–2)

| # | Task | Deliverable | Done |
|---|---|---|---|
| 1.1 | Postgres + pgvector setup | Docker Compose with PG 16 + pgvector extension, schema applied | ☐ |
| 1.2 | Webhook receiver | HTTP endpoint that validates GitLab webhooks, writes to `indexer_jobs`, returns `202` | ☐ |
| 1.3 | Indexer skeleton | Reads from job table, fetches diff from GitLab API, logs changed files | ☐ |
| 1.4 | Skip list & file filtering | Configurable ignore patterns (YAML config), binary detection | ☐ |
| 1.5 | GitLab API client | Authenticated client for compare/file endpoints, rate limit handling | ☐ |

### Phase 2 — Indexing Pipeline (Weeks 3–4)

| # | Task | Deliverable | Done |
|---|---|---|---|
| 2.1 | Line-based chunking (fallback) | Fixed-window chunking with overlap — baseline for all languages | ☐ |
| 2.2 | Tree-sitter integration | Language-aware boundary detection for Java, Python, TS, Go | ☐ |
| 2.3 | Embedding generation | OpenAI client with batching (20/call), rate limiting (token bucket), retry | ☐ |
| 2.4 | Chunk upsert & deletion | Transactional per-commit: insert new, delete removed, update indexer_state | ☐ |
| 2.5 | Indexer state tracking | `indexer_state` table updates, idempotent reprocessing on retry | ☐ |
| 2.6 | End-to-end test | Push to test repo → verify chunks appear in DB with correct metadata | ☐ |

### Phase 3 — Retrieval (Weeks 5–6)

| # | Task | Deliverable | Done |
|---|---|---|---|
| 3.1 | MCP service — vector search | `POST /search` with structural filters + pgvector ANN | ☐ |
| 3.2 | MCP service — full-text search | `tsvector` ranking, keyword match mode | ☐ |
| 3.3 | MCP service — hybrid mode | Combined scoring (vector + fulltext), strategy selection | ☐ |
| 3.4 | Staleness calculation | Compute age from `commit_sha` vs repo HEAD | ☐ |
| 3.5 | Response metadata | Raw scores, filter stats, query timing, candidate counts | ☐ |
| 3.6 | Health endpoint | `/health` with repo count, chunk count, connection status | ☐ |
| 3.7 | Retrieval quality test | Golden-set of 20 queries with expected results, measure recall@10 | ☐ |

### Phase 4 — Operationalization (Week 7)

| # | Task | Deliverable | Done |
|---|---|---|---|
| 4.1 | Admin UI / CLI | Repo index status, chunk counts, error log, search tester | ☐ |
| 4.2 | Monitoring & alerting | Indexing lag, queue depth, embedding API errors, PG bloat metrics | ☐ |
| 4.3 | Full re-index capability | CLI command to re-index a repo from scratch (for model changes) | ☐ |
| 4.4 | Vacuum scheduling | Automated `VACUUM` for chunks table, bloat monitoring | ☐ |
| 4.5 | Load testing | Synthetic workload: 50 repos, 10K files, concurrent searches | ☐ |

### Phase 5 — Integration (Week 8)

| # | Task | Deliverable | Done |
|---|---|---|---|
| 5.1 | Agent integration | Connect first AI agent to MCP, validate end-to-end flow | ☐ |
| 5.2 | Feedback loop | Log `query → results → agent_action` for retrieval quality analysis | ☐ |
| 5.3 | Retrieval tuning | Adjust chunk sizes, scoring weights based on real usage data | ☐ |
| 5.4 | Documentation finalization | Architecture doc, API reference, runbook, onboarding guide | ☐ |

---

## 6. Operational Runbook

### 6.1 Failure Scenarios & Response

| Scenario | Detection | Impact | Response |
|---|---|---|---|
| **Webhook delivery failure** | GitLab webhook log shows failures | Missed events, stale index | Check receiver health. GitLab retries. If receiver was down, manual re-index from last SHA |
| **Embedding API outage** | Indexer error logs, queue depth rising | Indexing paused, new code not searchable | Jobs stay in queue (no data loss). Alert if queue > 1000. Will auto-recover on API restoration |
| **Partial commit indexing failure** | `indexer_state.status = 'error'` | Inconsistent chunks for one commit | Investigate error, fix, re-trigger. Indexing is idempotent |
| **pgvector query degradation** | Search latency p99 > 500ms | Slow agent responses | Check `VACUUM` status, index bloat, chunk count. Consider partitioning |
| **Embedding model deprecation** | Provider announcement | Must re-embed all chunks | Update config, run `reindex-all` CLI, verify chunk counts |
| **Disk space exhaustion** | PG alerts, `pg_database_size()` | Database goes read-only | Emergency `VACUUM FULL`, add storage, review retention |
| **GitLab API rate limit** | 429 responses in indexer logs | Indexing throttled | Backoff is automatic. For bulk re-index, cache file contents |

### 6.2 Key Metrics to Monitor

| Metric | Source | Alert Threshold |
|---|---|---|
| **Indexing lag** | `now() - max(indexed_at)` per repo | > 10 min after push |
| **Queue depth** | `COUNT(*) FROM indexer_jobs WHERE status = 'pending'` | > 500 |
| **Chunk count** | `COUNT(*) FROM chunks` (total and per repo) | Sudden drop > 10% |
| **Search latency** | MCP service metrics (p50, p95, p99) | p99 > 500ms |
| **Embedding API errors** | Indexer error counter | > 10/min |
| **Embedding API cost** | Token usage tracking | > $X/day (budget-dependent) |
| **PG table bloat** | `pg_stat_user_tables.n_dead_tup` | > 100K dead tuples |
| **HNSW index size** | `pg_relation_size('idx_chunks_embedding')` | > 80% of available memory |

### 6.3 Common Operations

**Re-index a single repo:**
```bash
./ekl-cli reindex --repo=backend-api --from-scratch
```

**Re-index all repos (after embedding model change):**
```bash
./ekl-cli reindex --all --new-model=text-embedding-3-large
```

**Check indexing status:**
```bash
./ekl-cli status
# Output:
# REPO             LAST SHA      INDEXED AT           CHUNKS   STATUS
# backend-api      abc123...     2026-05-11 00:30:00  12,450   ok
# auth-service     def456...     2026-05-11 00:28:00   3,200   ok
# frontend         789abc...     2026-05-10 23:15:00  18,700   ok
```

**Purge dead chunks (orphaned by deleted files):**
```bash
./ekl-cli gc --dry-run    # preview
./ekl-cli gc --execute    # actually delete
```

---

## 7. Risks & Mitigations

| # | Risk | Likelihood | Impact | Mitigation |
|---|---|---|---|---|
| R1 | **Bad chunk boundaries → poor retrieval** | High | High | Invest in tree-sitter chunking early. Measure retrieval quality with golden-set queries (Phase 3.7) |
| R2 | **Embedding model deprecation/change** | Medium | High | Store `embedding_model` per chunk. Build re-index CLI from day one (Phase 4.3) |
| R3 | **pgvector scaling ceiling (~5-10M vectors)** | Low (MVP) | Medium | MCP abstraction allows backend swap. Monitor vector count. Partition if needed |
| R4 | **GitLab API rate limits during bulk operations** | Medium | Low | Exponential backoff in GitLab client. Cache file contents during re-index |
| R5 | **Stale context causing agent errors** | High | Medium | Return `staleness_seconds` in every result. Agents weigh recency in their logic |
| R6 | **Webhook event loss during downtime** | Medium | Medium | Durable queue absorbs. Periodic consistency check (compare HEAD vs `indexer_state`) |
| R7 | **Large monorepo overwhelming indexer** | Low | Medium | Skip list reduces scope. Concurrent file processing. Queue backpressure |
| R8 | **Sensitive code/docs indexed (secrets, credentials, PII)** | **High** | **High** | Run gitleaks/trufflehog in Phase 1 indexer as a pre-chunk step; reject and alert on hits. Skip `.env`, credential files at filesystem level. Doc repo lint also blocks frontmatter-flagged sensitive notes from indexing |
| R9 | **Doc-repo / code-repo content drift** (project notes describing stale architecture) | Medium | Medium | Project notes (`50_PROJECTS/*`) MUST link to their code repo (linter requirement). Periodic audit: compare `updated` field against code-repo last commit; flag stale notes in Admin UI |
| R10 | **Cross-tenant content leakage via shared index** | Medium | High | Per-repo ACL filter in MCP (`filters.repos` restricted to caller-visible repos). Enforced server-side from caller identity, not trusted from client. See moved item in §8 |

---

## 8. Explicit Non-Goals (MVP)

| Excluded | Rationale | Revisit When |
|---|---|---|
| **AST / dependency graphs** | High complexity, unclear ROI until basic retrieval is validated | After measuring retrieval quality gaps that structural info would solve |
| **Multi-repo federation** | Single-repo queries cover ~90% of use cases | When cross-repo questions become frequent in agent logs |
| **LLM reranking** | Adds latency, cost, and non-determinism | When structural + semantic ranking shows clear recall gaps in golden-set tests |
| **Autonomous agents** | Risk of uncontrolled actions; trust in retrieval not yet established | After retrieval quality is proven and agent guardrails are in place |
| **Impact analysis** | Requires dependency graph (excluded above) | Post-MVP with AST integration |
| **Real-time streaming** | Batch indexing on push events is sufficient for MVP | If <1min freshness becomes a requirement |

> Previously listed: **Multi-tenant isolation** — moved to Risks (R10) because the doc repo makes ACL a day-one requirement, not a post-MVP concern. Per-repo ACL filter at MCP is part of Phase 3.

---

## 9. Decision Log

| Date | Decision | Context | Alternatives Considered |
|---|---|---|---|
| 2026-05-11 | Use pgvector over dedicated vector DB | Unified ops, transactional consistency, simpler MVP | Qdrant (better perf, more ops), Pinecone (managed, vendor lock-in) |
| 2026-05-11 | Indexer and MCP as separate services | Different scaling profiles, failure modes, deployment cadences | Single service (simpler but couples read/write paths) |
| 2026-05-11 | MCP does no reranking or reasoning | Determinism, explainability, agent autonomy | LLM reranking (better relevance, non-deterministic, costly) |
| 2026-05-11 | Tree-sitter for chunk boundaries | Language-aware splitting without full AST complexity | Regex-based (fragile), full AST (overengineered for chunking), fixed-window (poor quality) |
| 2026-05-11 | `text-embedding-3-small` as MVP model | Good cost/quality ratio, 1536d well within pgvector comfort zone | `text-embedding-3-large` (better quality, 3072d, higher cost and storage) |
| 2026-05-11 | Durable queue between webhook and indexer | Decouple availability from processing; handle GitLab's 10s webhook timeout | Direct processing (simpler, risk of event loss during downtime) |
| 2026-05-11 | Structural filtering before semantic search | Eliminates wrong-context results; reduces vector search space | Semantic-only (faster to build, worse precision) |
| 2026-05-11 | Domain-doc repo as second class of source-of-truth | Without a curated seed corpus, embedding retrieval returns noise on day-1 for domain questions. Doc repo is bootstrap-critical | Code-only retrieval (cheaper but useless for conceptual queries); standalone wiki (drift, not in git) |
| 2026-05-11 | `to_tsvector('simple')` instead of `'english'` | Correct for both code identifiers (`getUser`, `handle_error`) and Ukrainian content in doc repo. English stemming breaks both | Per-language tsvector columns (operational overhead, multi-config queries); accept stemming-induced misses |
| 2026-05-11 | `embedding_priority` as explicit score multiplier (1.2 / 1.0 / 0.8) | Makes the frontmatter field actually do something. Documented, tunable, deterministic | Decorative field (cruft); priority as filter (binary, less expressive) |
| 2026-05-11 | Wiki-link graph as separate `note_links` table | Cheap graph expansion at retrieval, ground-truth signal for tuning, lint-time link validation | Inline JSON column (no joins, no indexes); ignore links (wastes Obsidian's structure) |
| 2026-05-11 | `00_INBOX/` excluded from indexing | Drafts pollute search; promotion via folder move is explicit and reviewable | Index everything (noise); status field in frontmatter (requires every draft to be schema-compliant) |
| 2026-05-11 | Multi-tenant isolation moved from Non-Goals to Risk (R10) | Doc repo brings team-private domain notes into scope. Per-repo ACL is now a day-one MCP requirement, not post-MVP | Trust callers (unsafe); defer until pain (will hit at first cross-team demo) |
