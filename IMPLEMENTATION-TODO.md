# Engineering Knowledge Layer — Implementation TODO

> **Companion to:** [ARCHITECTURE.md](./ARCHITECTURE.md), [DOC-REPO-SPEC.md](./DOC-REPO-SPEC.md)
> **How to use:** work top-to-bottom. Each task has explicit dependencies (`Depends on:`), concrete steps, and an acceptance check. Don't skip the acceptance check — it's how you know the task is actually done. Mark `[x]` when complete.
> **Conventions:**
> - **`[CODE]`** = engineering task (writing code, running scripts)
> - **`[HUMAN]`** = curation/content task (writing notes, decisions)
> - **`[OPS]`** = infrastructure / configuration task
> - **`~Effort`** is rough: S = under a day, M = 1–3 days, L = 3+ days

---

## Index

- [Phase 0 — Domain Corpus Bootstrap](#phase-0--domain-corpus-bootstrap-week-0)
- [Phase 1 — Foundation](#phase-1--foundation-weeks-12)
- [Phase 2 — Indexing Pipeline](#phase-2--indexing-pipeline-weeks-34)
- [Phase 3 — Retrieval](#phase-3--retrieval-weeks-56)
- [Phase 4 — Operationalization](#phase-4--operationalization-week-7)
- [Phase 5 — Integration](#phase-5--integration-week-8)
- [Cross-cutting](#cross-cutting-do-throughout)

---

## Phase 0 — Domain Corpus Bootstrap (Week 0)

> Goal: seed the doc repo with enough curated knowledge that, once Phase 1+ is live, retrieval is immediately useful. Phase 0 runs in parallel with Phase 1 engineering — content gates *value*, not engineering progress.

### `[ ]` 0.1 Create doc-repo skeleton — `[HUMAN] [OPS]` `~S`

**Depends on:** nothing

**Steps:**
1. Create a new GitLab project `<org>/doc-repo` (private by default).
2. Clone locally. Create the folder tree exactly as in [DOC-REPO-SPEC.md §2](./DOC-REPO-SPEC.md#2-folder-taxonomy):
   ```
   _assets/  00_INBOX/
   10_CONCEPTS/{math,ai,cs,aws,systems}/
   20_PATTERNS/
   30_TECH/{aws,kubernetes,cloud,networking}/
   40_SYSTEMS/  50_PROJECTS/
   90_META/{templates,schemas}/
   ```
3. Add a placeholder `.gitkeep` in each empty leaf folder so git tracks them.
4. Write a short `README.md` at repo root: 1 paragraph on purpose + link to DOC-REPO-SPEC.md.
5. Add `.gitignore` for `.DS_Store`, `*.swp`, `.obsidian/workspace*` (Obsidian per-user state — don't commit).
6. Commit + push.

**Acceptance:** repo exists in GitLab; folder tree visible in GitLab UI; README references DOC-REPO-SPEC.md by URL.

---

### `[ ]` 0.2 Author note template + frontmatter schema — `[HUMAN]` `~S`

**Depends on:** 0.1

**Steps:**
1. Copy the template from [DOC-REPO-SPEC.md §3](./DOC-REPO-SPEC.md#3-note-template) to `90_META/templates/note.md`.
2. Write the JSON Schema at `90_META/schemas/frontmatter.schema.json` from [DOC-REPO-SPEC.md §4](./DOC-REPO-SPEC.md#4-frontmatter-schema). Required fields: `id`, `title`, `type`, `domain`, `language`, `created`, `updated`, `version`. Enum values exactly as listed.
3. Validate the schema is itself valid JSON Schema (e.g. `npx ajv compile -s 90_META/schemas/frontmatter.schema.json`).
4. Commit.

**Acceptance:** `ajv compile` exits 0; opening `note.md` in Obsidian shows the template with placeholders.

---

### `[ ]` 0.3 Linter (pre-commit + CI) — `[CODE]` `~M`

**Depends on:** 0.2

**Steps:**
1. Pick a stack: Python (`ruamel.yaml` + `jsonschema` + click) or Node (`gray-matter` + `ajv` + `commander`). Either is fine; pick what your team will maintain.
2. Implement strict checks from [DOC-REPO-SPEC.md §5](./DOC-REPO-SPEC.md#5-linting-rules):
   - Frontmatter validates against JSON Schema
   - `id` unique across repo
   - Filename equals `<id>.md`
   - All `[[link]]` targets resolve (collect all `id`s + filenames in pass 1, validate links in pass 2)
   - H1 equals frontmatter `title`
   - `type: project` notes contain at least one external URL or `[[code-repo:*]]` reference
   - Secrets scan: shell out to `gitleaks detect --no-git --source <file>` or `trufflehog filesystem <file>`
3. Implement auto-fixes:
   - Stamp `created` to today if missing
   - Stamp `updated` to today on any modification
   - Generate `id` from `<folder-namespace>-<slugified-title>` if missing
4. Implement loose checks (warning, exit 0): `## Definition` or `## Summary` present, body length > 100 chars, etc.
5. Wire as `.pre-commit-config.yaml` hook (using `pre-commit` framework).
6. Wire as GitLab CI job that runs on every MR. CI uses **strict only** (no auto-fix).
7. Write 5-10 unit tests covering: valid note, missing required field, broken link, duplicate id, secret in content.

**Acceptance:** running `lint <repo>` on a clean repo exits 0; on each of the 5 bad-test-cases exits non-zero with a clear error pointing to file + line; CI job runs on a test MR and blocks merge on a deliberately-broken note.

---

### `[ ]` 0.4 Seed content — `[HUMAN]` `~L`

**Depends on:** 0.3 (so linter catches mistakes early)

**Steps:**
1. Identify ~20 high-leverage notes by asking: *"What domain knowledge would we lose if the senior people left tomorrow?"* Examples:
   - 5 in `10_CONCEPTS/` covering core concepts (e.g. `vpc`, `event-sourcing`, `gradient-descent`, `b-tree`, `cap-theorem`)
   - 5 in `20_PATTERNS/` (e.g. `cqrs`, `saga`, `ports-and-adapters`, `outbox`, `circuit-breaker`)
   - 5 in `30_TECH/` (e.g. `dynamodb-pricing`, `lambda-cold-start`, `pdb`, `ingress-nginx`)
   - 3–5 in `50_PROJECTS/` describing your top systems (link to code repos)
2. For each note: copy `90_META/templates/note.md`, fill in mandatory frontmatter + `## Definition` + `## Summary` + at least one `[[link]]`.
3. Commit in small PRs (1-3 notes each) so reviewers actually read them.
4. Use `00_INBOX/` for half-formed thoughts during this phase — promote to taxonomy folder when done.

**Acceptance:** ≥20 notes outside `00_INBOX/`, all passing strict lint; running the Obsidian graph view shows a connected component (not 20 isolated dots — links matter).

---

### `[ ]` 0.5 Obsidian vault setup — `[HUMAN] [OPS]` `~S`

**Depends on:** 0.1

**Steps:**
1. Open the doc-repo folder in Obsidian → "Open folder as vault".
2. Configure:
   - Templates plugin (core) → templates folder: `90_META/templates`
   - Default new-note location: `00_INBOX/`
   - Wiki-link format: shortest path
   - Graph view: enable, color by top-level folder
3. Recommended community plugins (document in README, do **not** auto-install): `templater`, `dataview`, `obsidian-git`.
4. Commit `.obsidian/app.json`, `.obsidian/core-plugins.json`, `.obsidian/graph.json`. Add `.obsidian/workspace*` and `.obsidian/cache` to `.gitignore`.

**Acceptance:** another team member can clone the repo, open in Obsidian, and immediately create a new note from template via `Ctrl+P → Templates: Insert template`.

---

## Phase 1 — Foundation (Weeks 1–2)

> Goal: empty pipe end-to-end. Webhook in → job in queue → indexer dequeues and logs.

### `[ ]` 1.1 Postgres + pgvector setup — `[OPS] [CODE]` `~S`

**Depends on:** nothing

**Steps:**
1. Create `docker-compose.yml` at repo root with `postgres:16` + `ankane/pgvector` extension image (or `pgvector/pgvector:pg16`).
2. Run the full DDL from [ARCHITECTURE.md §3.3](./ARCHITECTURE.md#33-postgresql--pgvector-storage) — `chunks`, `note_links`, `indexer_jobs` (from §3.1), `indexer_state` tables + all indexes.
3. Verify HNSW works: insert 100 random vectors, run a `<=>` query, confirm results.
4. Write a `Makefile`: `make db-up`, `make db-down`, `make db-reset`, `make db-migrate`.
5. Pick a migration tool (Flyway, sqitch, or hand-rolled). Migrations live in `migrations/`.

**Acceptance:** `make db-reset` → fresh DB with all tables; `psql -c "\d+ chunks"` shows all 20+ columns including `source_kind`, `doc_id`, `embedding_priority`; `SELECT * FROM pg_indexes WHERE tablename = 'chunks'` shows HNSW index.

---

### `[ ]` 1.2 Webhook receiver — `[CODE]` `~M`

**Depends on:** 1.1

**Steps:**
1. Pick a service framework (FastAPI / Spring Boot / Express — match your team's stack).
2. Implement `POST /webhook/gitlab`:
   - Validate `X-Gitlab-Token` header against shared secret (env var `GITLAB_WEBHOOK_SECRET`). Reject 401 on mismatch.
   - Parse payload for `object_kind ∈ {push, merge_request, tag_push}`.
   - Extract `project_id`, `ref`, `before`, `after`, `changed_files` (from `commits[].modified|added|removed`).
   - Look up repo's `source_kind` in `indexer_state` (default `code` for new repos until manually configured).
   - INSERT into `indexer_jobs` with `ON CONFLICT (project_id, after_sha) DO NOTHING` (idempotent).
   - Return `202 Accepted` within 1s.
3. Implement `GET /health` returning `{status, db_connection, jobs_pending_count}`.
4. Add structured logging (JSON) — every event gets `request_id`, `project_id`, `after_sha`.

**Acceptance:** `curl -X POST -H "X-Gitlab-Token: $SECRET" -d @sample-webhook.json` → 202 in < 1s; row appears in `indexer_jobs`; replaying same payload does NOT create duplicate row.

---

### `[ ]` 1.3 Indexer skeleton (no chunking yet) — `[CODE]` `~M`

**Depends on:** 1.2, 1.5

**Steps:**
1. Long-running worker process. Loop:
   - `SELECT * FROM indexer_jobs WHERE status = 'pending' ORDER BY id LIMIT 1 FOR UPDATE SKIP LOCKED;`
   - UPDATE status → 'processing', started_at = now()
   - Fetch GitLab compare diff (1.5)
   - Log affected files (don't chunk yet)
   - UPDATE status → 'done', completed_at = now()
   - On error: UPDATE status → 'error', attempts++, error_message; retry up to 3 times before 'dead'.
2. Graceful shutdown: SIGTERM → finish current job, then exit. Don't drop jobs in 'processing'.
3. Run as a separate process from the webhook receiver. Same Docker compose.
4. Add structured logging matching webhook receiver's request_id where available.

**Acceptance:** push to a test repo → webhook → job appears as 'pending' → indexer picks up within 5s → logs list of changed files → status becomes 'done'.

---

### `[ ]` 1.4 Skip list & file filtering — `[CODE]` `~S`

**Depends on:** 1.3

**Steps:**
1. YAML config `config/skip-list.yaml` with sections from [ARCHITECTURE.md §3.2](./ARCHITECTURE.md#32-indexer-service): `patterns`, `directories`, `binaries`, `lock_files`, plus `doc_repo_specific`.
2. Implement `should_skip(file_path, source_kind) -> bool` with unit tests for each category.
3. Wire into indexer: filter `changed_files` before processing.
4. For doc-repo, also skip `00_INBOX/`, `_assets/`, `90_META/templates/`, `90_META/schemas/`, `.obsidian/`.

**Acceptance:** unit tests pass for all skip categories; pushing a `node_modules/foo.js` change does not produce any chunks; pushing to `00_INBOX/draft.md` does not produce chunks.

---

### `[ ]` 1.5 GitLab API client — `[CODE]` `~M`

**Depends on:** nothing (can be done before 1.3)

**Steps:**
1. Wrap GitLab REST API with a thin typed client. Auth via `PRIVATE-TOKEN` env var (project access token, not personal).
2. Methods needed for MVP:
   - `compare(project_id, from_sha, to_sha) -> CompareResult` — returns added/modified/removed file paths
   - `get_file(project_id, ref, path) -> str` — raw file content
   - `get_repo_head(project_id) -> sha` — for `indexer_state` consistency checks
3. Implement rate-limit handling: read `RateLimit-Remaining` / `RateLimit-Reset` headers; if remaining < 10, sleep until reset.
4. Implement retry-on-5xx with exponential backoff (3 tries, 1s/2s/4s).
5. Don't retry on 4xx (except 429).

**Acceptance:** integration test against a real GitLab project: compare two SHAs returns expected file list; get_file returns content for an existing path; 404 raises typed `NotFoundError`; deliberate auth failure raises typed `AuthError`.

---

## Phase 2 — Indexing Pipeline (Weeks 3–4)

> Goal: changes pushed to GitLab end up as chunks in `chunks` table, with embeddings, with correct metadata.

### `[ ]` 2.1 Line-based chunking (fallback) — `[CODE]` `~S`

**Depends on:** 1.5

**Steps:**
1. Implement `chunk_by_lines(content, target_tokens=300, overlap_tokens=50) -> List[Chunk]`.
2. Token counting: use `tiktoken` (matches OpenAI tokenization) for `cl100k_base`.
3. Each chunk has `start_line`, `end_line`, content.
4. Unit tests: 100-line file → ~5 chunks with overlap; empty file → 0 chunks; 1-line file → 1 chunk.

**Acceptance:** chunker handles any UTF-8 text input deterministically; tests pass.

---

### `[ ]` 2.2 Tree-sitter chunking (code) — `[CODE]` `~L`

**Depends on:** 2.1

**Steps:**
1. Add `tree-sitter` + language grammars for: Java, Python, TypeScript, Go (MVP).
2. Implement `chunk_by_ast(content, language) -> List[Chunk]`:
   - Parse to AST
   - Walk top-level declarations matching node types from [ARCHITECTURE.md §3.2](./ARCHITECTURE.md#code-chunking-strategy) table
   - Each declaration → one chunk; if > 1000 tokens, fall back to line-based within that declaration
   - Tag each chunk with `chunk_type ∈ {function, class, doc, config, block}`
3. Fallback to `chunk_by_lines` for unsupported languages.
4. Unit tests: feed a 3-function Python file → 3 chunks, each with correct line ranges + `chunk_type=function`.

**Acceptance:** chunking 10 sample files across 4 languages produces sensible boundaries (no mid-function splits unless function > 1000 tokens); chunk_type correctly populated.

---

### `[ ]` 2.3 Markdown chunking (doc) — `[CODE]` `~M`

**Depends on:** 2.1, 0.3 (uses same JSON schema for validation)

**Steps:**
1. Implement `chunk_markdown(content) -> Tuple[ParsedFrontmatter, List[Chunk], List[WikiLink]]`:
   - **Step 1 — Frontmatter parse:** extract YAML using `python-frontmatter` or `gray-matter`. Validate against `frontmatter.schema.json`. Reject on schema fail.
   - **Step 2 — Obsidian preprocess:** expand `![[embed]]` (max depth 2), normalize `> [!callout]` to blockquotes, strip `%% comments %%`.
   - **Step 3 — Wiki-link extract:** regex `\[\[([^\]|#]+)(?:#([^\]|]+))?(?:\|([^\]]+))?\]\]` → collect (target, anchor, alias). Resolve `target` to `dst_doc_id` (lookup table built in pass 1 over all docs).
   - **Step 4 — Heading split:** tree-sitter-markdown; split at `##` H2 boundaries when `chunk_strategy: headings`. H1+intro becomes the first chunk.
   - **Step 5 — Emit:** each chunk inherits frontmatter fields → stored in `doc_id`, `doc_type`, `domain`, etc.
2. Unit tests: valid note → N chunks with correct metadata; missing required field → ValidationError; `[[broken-link]]` → recorded but not blocking (linter catches at commit-time, not index-time).

**Acceptance:** running on a test note from `10_CONCEPTS/aws/vpc.md` produces ~6 chunks (one per ##), each with `doc_id=concepts-aws-vpc`, `domain=aws`, `embedding_priority=high`.

---

### `[ ]` 2.4 Embedding generation — `[CODE]` `~M`

**Depends on:** 2.1

**Steps:**
1. Implement `EmbeddingClient` interface; concrete `OpenAIEmbeddingClient` for MVP.
2. Model: `text-embedding-3-small`, 1536 dims. Store model name on each chunk.
3. Batching: up to 20 chunks per API call.
4. Rate limiting: token-bucket capped at 3000 RPM (Tier 1). When near cap, sleep; do not drop.
5. Retry: 3x exponential backoff on transient errors (5xx, 429). Permanent failure (400 on input) → mark chunk's job as 'error'.
6. Track token usage per call → log for cost monitoring (4.2 will alert on threshold).

**Acceptance:** unit test with mocked HTTP: 50 chunks → 3 batches of 20/20/10; mock 429 once → retry succeeds; token counter increments correctly.

---

### `[ ]` 2.5 Chunk upsert & deletion (transactional) — `[CODE]` `~M`

**Depends on:** 2.2, 2.3, 2.4, 1.1

**Steps:**
1. Implement `process_file(job, file_path, content, source_kind)`:
   - Dispatch to `chunk_by_ast` or `chunk_markdown` based on `source_kind`
   - Embed all chunks (batched)
   - In a single transaction:
     a. `DELETE FROM chunks WHERE repo_id=? AND file_path=?` (remove old chunks for this file)
     b. `DELETE FROM note_links WHERE src_doc_id IN (SELECT doc_id FROM old_chunks)`
     c. `INSERT` new chunks
     d. `INSERT` new note_links rows (for doc source_kind)
2. Implement `process_deleted_file(job, file_path)`:
   - Same as above but skip insert (just delete old).
3. For doc source: after processing all files in a commit, update `note_links` consistency (re-resolve any dangling links pointing to newly-existing docs).

**Acceptance:** push 1 commit modifying 3 files → exactly 3 file-groups of chunks rewritten; push commit deleting 1 file → its chunks gone, others untouched; chunk-count delta matches.

---

### `[ ]` 2.6 Indexer state tracking — `[CODE]` `~S`

**Depends on:** 2.5

**Steps:**
1. After each successful job, UPDATE `indexer_state` SET `last_commit_sha = job.after_sha`, `last_indexed_at = now()`, `chunk_count = (SELECT count(*) FROM chunks WHERE repo_id = ?)`.
2. On first-seen repo, INSERT row with `source_kind` from job (set by webhook receiver).
3. On error: SET `status = 'error'`, don't update `last_commit_sha` (so next push retries from same baseline).
4. Idempotency: reprocessing a commit (job with same after_sha) must produce identical end-state.

**Acceptance:** push commit X → row in `indexer_state` shows `last_commit_sha = X`; replay job → no change in `chunks` or `indexer_state` (idempotent).

---

### `[ ]` 2.7 End-to-end test — `[CODE] [OPS]` `~S`

**Depends on:** 2.6

**Steps:**
1. Spin up local stack via `docker-compose`: postgres, webhook receiver, indexer worker.
2. Create a test GitLab project with 1 README + 1 Python file + 1 markdown note (using DOC-REPO-SPEC template).
3. Configure webhook → local receiver (use ngrok or similar).
4. Push 3 commits sequentially; for each, assert:
   - Job appears in `indexer_jobs`
   - Within 10s, status = 'done'
   - `chunks` table has expected rows
5. Document the test in `test/e2e/README.md` as a manual replay procedure.

**Acceptance:** test runs from a clean state and passes; chunk counts match expectations.

---

## Phase 3 — Retrieval (Weeks 5–6)

> Goal: agents can query and get useful, explainable results.

### `[ ]` 3.1 MCP service — vector search — `[CODE]` `~M`

**Depends on:** 2.7

**Steps:**
1. New service `mcp-retrieval`. Pick MCP framework (Anthropic's MCP Python or TS SDK).
2. Implement `POST /search` (or MCP tool `search`):
   - Accept request schema from [ARCHITECTURE.md §3.4](./ARCHITECTURE.md#34-mcp-retrieval-service)
   - Embed query (same model as chunks, store as embedding_model param default)
   - Build SQL: structural WHERE (repos, paths, languages, chunk_types, source_kinds, doc_types, domains, tags, content_languages, embedding_model)
   - ORDER BY `embedding <=> $1 LIMIT $limit`
3. Return chunks with raw vector score (no fulltext yet).
4. Set `ef_search = 100` (PG session-level: `SET hnsw.ef_search = 100`) for recall/latency balance.

**Acceptance:** known query against seed data returns expected top-K (manual eyeball check on 5 queries); latency p50 < 100ms on 50K chunks; missing `embedding_model` filter defaults to active model.

---

### `[ ]` 3.2 MCP service — fulltext search — `[CODE]` `~S`

**Depends on:** 3.1

**Steps:**
1. Add strategy = `"fulltext"`:
   - SQL: `WHERE content_tsv @@ plainto_tsquery('simple', $1) ORDER BY ts_rank(content_tsv, plainto_tsquery('simple', $1)) DESC LIMIT $limit`
2. Return chunks with raw ts_rank score.

**Acceptance:** querying for exact symbol `handleAuthError` finds it via fulltext even when vector search ranks it low; query in Ukrainian (e.g. "автентифікація") works (`simple` doesn't stem).

---

### `[ ]` 3.3 MCP service — hybrid mode — `[CODE]` `~M`

**Depends on:** 3.1, 3.2

**Steps:**
1. Strategy = `"hybrid"` (default):
   - Run both queries, take union top-2K (or so) of vector + fulltext
   - For each candidate: compute `vector_norm`, `fulltext_norm` (clamp ts_rank / 20.0)
   - `base = 0.7 * vector_norm + 0.3 * fulltext_norm`
   - `combined = base * priority_multiplier(embedding_priority)`
   - Sort by `combined` desc, take top-`limit`
2. Return **all** seven scores per chunk: `vector`, `fulltext`, `vector_norm`, `fulltext_norm`, `base`, `priority_multiplier`, `combined`.
3. Include `metadata.scoring = {alpha: 0.7, beta: 0.3, priority_weights: {...}}` in response.

**Acceptance:** querying with mixed code+concept matches surfaces both; `priority_multiplier` of 1.2 visibly promotes `high`-priority doc chunks above similar-scoring `normal` ones; all 7 score fields present in response.

---

### `[ ]` 3.4 Indexed-age (replaces staleness) — `[CODE]` `~S`

**Depends on:** 3.1

**Steps:**
1. Compute `indexed_age_seconds = now() - chunks.indexed_at` per result.
2. Return as response field.
3. Document in API contract that this is the local index age, not HEAD divergence (HEAD-divergence is observable via Admin UI; see 4.1).

**Acceptance:** result includes `indexed_age_seconds`; value increases linearly between two queries 60s apart.

---

### `[ ]` 3.5 Response metadata — `[CODE]` `~S`

**Depends on:** 3.3

**Steps:**
1. Populate `metadata`:
   - `total_candidates` — count after structural filter, before ANN
   - `after_structural_filter` — same (redundant for now; kept for symmetry)
   - `strategy_used`
   - `scoring.{alpha, beta, priority_weights}`
   - `query_time_ms` — wall clock

**Acceptance:** sample response matches spec; `query_time_ms` realistic (single-digit to low-hundreds).

---

### `[ ]` 3.6 Graph expansion (`expand_links`) — `[CODE]` `~M`

**Depends on:** 3.3

**Steps:**
1. After scoring top-K, if `expand_links=true`:
   - Collect `dst_doc_id` set from `note_links WHERE src_chunk_id IN (top-K chunk ids)`
   - For each distinct `dst_doc_id` not already in results: fetch top chunk (`ORDER BY embedding_priority CASE high=0 normal=1 low=2, indexed_at DESC LIMIT 1`)
   - Mark with `via = "link_from:<src_doc_id>"`
   - Append to results (don't re-sort — keep search-then-link order so caller knows what came from where)
2. Cap total link-expanded additions at `limit` to bound response size.

**Acceptance:** querying a note with 3 `[[links]]` and `expand_links=true` returns the original plus up to 3 link-related chunks; `via` field correctly populated; `expand_links=false` returns no link entries.

---

### `[ ]` 3.7 Health endpoint — `[CODE]` `~S`

**Depends on:** 3.1

**Steps:**
1. `GET /health` returns:
   - `status` ("ok" / "degraded")
   - `indexed_repos` count
   - `total_chunks` count
   - `oldest_index_age_seconds` — `now() - min(last_indexed_at)` across `indexer_state`
   - `pg_connection` ("ok" / error message)

**Acceptance:** endpoint responds < 100ms; `status` reflects underlying DB state.

---

### `[ ]` 3.8 Retrieval quality test (golden set) — `[CODE] [HUMAN]` `~M`

**Depends on:** 3.6, ≥20 seed docs from 0.4

**Steps:**
1. Define ~20 representative queries that real agents will ask. Mix:
   - "Where is auth middleware defined?" (code)
   - "What is CQRS?" (concept)
   - "How do we use DynamoDB?" (tech)
   - "Show me the order pipeline architecture" (system)
   - Multi-language: "як ми робимо CQRS у нас" (uk)
2. For each query, manually identify expected top results (chunk IDs or file paths).
3. Implement a test that runs each query and measures recall@10 (% of expected results appearing in top 10).
4. Set baseline target: recall@10 ≥ 0.7. Track in CI.

**Acceptance:** test harness exists and runs; current recall@10 documented as baseline; failures show diff between expected and actual top-10.

---

## Phase 4 — Operationalization (Week 7)

### `[ ]` 4.1 Admin UI / CLI — `[CODE]` `~M`

**Depends on:** 3.7

**Steps:**
1. Pick **CLI first** (easier MVP). Web UI optional.
2. CLI commands (per [ARCHITECTURE.md §6.3](./ARCHITECTURE.md#63-common-operations)):
   - `ekl-cli status` — table of repos, last sha, last indexed at, chunk count, status, **HEAD divergence** (compare `last_commit_sha` to `git_client.get_repo_head(repo_id)`)
   - `ekl-cli reindex --repo=<name> [--from-scratch]` — wipe + re-process
   - `ekl-cli reindex --all --new-model=<model>` — model migration
   - `ekl-cli gc [--dry-run|--execute]` — purge orphans (chunks whose file no longer exists in repo HEAD)
   - `ekl-cli search "<query>" [--repo=...]` — call MCP, pretty-print results
3. If building web UI: server-rendered (Flask/Jinja). Pages: Repo Status, Errors, Chunk Explorer, Search Tester, Metrics.

**Acceptance:** `ekl-cli status` shows live data; `ekl-cli reindex --repo=foo` completes successfully and chunk_count updates; `ekl-cli gc --dry-run` reports orphans without mutating.

---

### `[ ]` 4.2 Monitoring & alerting — `[OPS] [CODE]` `~M`

**Depends on:** 4.1

**Steps:**
1. Expose Prometheus metrics from webhook receiver, indexer, MCP service:
   - `indexer_lag_seconds` per repo
   - `indexer_jobs_pending_count`
   - `mcp_search_duration_seconds` (histogram, p50/p95/p99)
   - `embedding_api_errors_total`
   - `embedding_tokens_used_total` (for cost tracking)
2. Define alerts per [ARCHITECTURE.md §6.2](./ARCHITECTURE.md#62-key-metrics-to-monitor) table thresholds.
3. Grafana dashboard with all 8 metrics on one page.

**Acceptance:** synthetic load (e.g. block embedding API) triggers alert within 1 min; dashboard shows current state.

---

### `[ ]` 4.3 Full re-index capability — `[CODE]` `~S`

**Depends on:** 4.1 (the CLI command itself)

**Steps:**
1. Make `reindex --all --new-model=X` actually work end-to-end:
   - Set `indexer_state.status = 'reindexing'` for each repo
   - Enqueue a "full reindex" job per repo (special `before_sha = NULL`)
   - Indexer detects `before_sha = NULL` → fetch full file tree, process all files
   - On completion: delete old-model chunks where `embedding_model != new_model`
2. Validate at end: count chunks per `embedding_model` — should all be new_model except residual in-flight from concurrent writes.

**Acceptance:** reindex a test repo with new model; chunk count post-reindex ≈ pre-reindex; embedding_model column shows new value; old-model rows == 0.

---

### `[ ]` 4.4 Vacuum & bloat monitoring — `[OPS]` `~S`

**Depends on:** 1.1

**Steps:**
1. Configure autovacuum aggressively on `chunks`:
   ```sql
   ALTER TABLE chunks SET (
     autovacuum_vacuum_scale_factor = 0.05,
     autovacuum_analyze_scale_factor = 0.02
   );
   ```
2. Cron weekly `VACUUM (VERBOSE, ANALYZE) chunks` outside business hours.
3. Alert in 4.2 on `n_dead_tup > 100K`.

**Acceptance:** after a heavy reindex, `n_dead_tup` drops back below 10K within an hour.

---

### `[ ]` 4.5 Load testing — `[CODE] [OPS]` `~M`

**Depends on:** 4.2

**Steps:**
1. Synthetic dataset: 50 repos, 10K files each → ~5M chunks (use generated fake repos).
2. Run k6 or similar against MCP `/search`:
   - 50 concurrent users, 30s sustained
   - Mix of vector, hybrid, link-expanded queries
3. Measure: p50, p95, p99 latency; error rate.
4. Tune: HNSW `ef_search`, connection pool size, indexer worker count.

**Acceptance:** p99 < 500ms at 50 concurrent users on 5M chunks; document the tuned settings.

---

### `[ ]` 4.6 Secrets scan in indexer — `[CODE]` `~S`

**Depends on:** 2.5

> Closes R8 from architecture (was Low/High, now High/High).

**Steps:**
1. Before chunking each file: pipe content through `gitleaks detect --no-git --pipe` or trufflehog.
2. On hit: reject the file (don't index), alert (4.2), log the rule that matched (not the secret itself).
3. Configurable allow-list for false positives.

**Acceptance:** test file containing `AWS_SECRET_ACCESS_KEY=AKIA...` does not produce any chunks; alert fires; log shows rule name.

---

## Phase 5 — Integration (Week 8)

### `[ ]` 5.1 Agent integration — `[CODE]` `~M`

**Depends on:** 3.8, 4.1

**Steps:**
1. Pick a first consumer (e.g. an internal Claude-based assistant, Cursor, or a custom agent).
2. Wire MCP server URL into agent config.
3. Define agent's tool schema referencing `search` with structured filters.
4. Run 10 representative real prompts through agent + MCP; review trace.

**Acceptance:** agent successfully calls MCP, receives results, incorporates them; 7/10 prompts give responses team considers "useful" by manual review.

---

### `[ ]` 5.2 Feedback loop logging — `[CODE]` `~M`

> **Important:** without this, retrieval tuning is blind. Don't skip.

**Depends on:** 5.1

**Steps:**
1. Log every query: `{request_id, query, filters, top_results: [chunk_ids+scores]}` to a `query_log` table or append-only file.
2. Log agent's downstream action where possible: which chunks it cited, whether the user accepted the answer.
3. Build a simple weekly report: top 50 queries, hit-rate, agent-cited chunks vs. unused top-K.

**Acceptance:** after 1 week of usage, report shows distribution of queries + which retrieval-quality issues to fix first.

---

### `[ ]` 5.3 Retrieval tuning — `[CODE] [HUMAN]` `~M`

**Depends on:** 5.2 (need real data, not synthetic)

**Steps:**
1. Review 5.2 report. Identify miss patterns:
   - Are misses fixable by chunking (boundaries wrong)?
   - By scoring weights (α/β)?
   - By embedding model (consider upgrading to `text-embedding-3-large`)?
   - By missing content in doc-repo (Phase 0 follow-up)?
2. Iterate: adjust one variable, re-run 3.8 golden set + measure 5.2 hit-rate.
3. Document changes in `ARCHITECTURE.md §9 Decision Log`.

**Acceptance:** at least one measurable improvement to recall@10 vs Phase 3.8 baseline.

---

### `[ ]` 5.4 Documentation finalization — `[HUMAN]` `~S`

**Depends on:** all above

**Steps:**
1. Refresh `ARCHITECTURE.md` decision log with any tuning/structural changes from 5.3.
2. Write a 1-page "Quick start for agents" — how to call the MCP, what filters mean, what scores mean.
3. Write a 1-page "Operator runbook condensed" — top 5 ops actions with copy-paste commands.

**Acceptance:** new team member can follow Quick Start and successfully call MCP in < 30 min.

---

## Cross-cutting (do throughout)

### `[ ]` X.1 Per-repo ACL (R10 mitigation) — `[CODE]` `~M`

> Was previously a Non-Goal; now required because doc-repo brings team-private notes into scope.

**Do this by Phase 3.** Steps:
1. Add `allowed_repos: [...]` to MCP request, **derived server-side from caller identity** (e.g., from an auth token mapped to a user-or-team), not trusted from the client payload.
2. Inject `AND repo_id = ANY($allowed_repos)` into every structural filter SQL.
3. Test: caller without access to repo X must not see any chunks from repo X in any response.

**Acceptance:** unauthorized-access test passes; manual review confirms no leakage paths in code.

---

### `[ ]` X.2 Webhook HMAC validation — `[CODE]` `~S`

> Already covered in 1.2 but called out separately so it's not forgotten.

**Acceptance:** request without valid `X-Gitlab-Token` matching `GITLAB_WEBHOOK_SECRET` → 401, no row in `indexer_jobs`.

---

### `[ ]` X.3 Embedding-model filter as default — `[CODE]` `~S`

> Prevents silent cross-model ANN comparisons during reindex transitions. Already covered in 3.1 filter; mention here so it stays enforced.

**Acceptance:** simulated split-state DB (chunks with two different `embedding_model` values) → MCP responses contain only one model's chunks per query.

---

## Done criteria for the whole project

The system is MVP-complete when:

- [ ] Phase 0 seed corpus exists (≥20 indexable notes in doc-repo)
- [ ] All Phase 1-5 tasks above are `[x]`
- [ ] Phase 3.8 golden-set recall@10 ≥ 0.7
- [ ] Phase 4.5 load test passes at target latency
- [ ] Phase 5.1 first agent integration is using the system in production
- [ ] Cross-cutting X.1, X.2, X.3 are verified
- [ ] No `[ ]` items remain that would block a second team onboarding
