# Domain-Doc Repository — Specification

> **Status:** MVP Design
> **Last updated:** 2026-05-11
> **Companion to:** [ARCHITECTURE.md](./ARCHITECTURE.md) (Engineering Knowledge Layer)
> **Principle:** Human-curated knowledge in git, structured by template, validated by linter, consumed by the same retrieval pipeline as code.

---

## Table of Contents

1. [Purpose & Scope](#1-purpose--scope)
2. [Folder Taxonomy](#2-folder-taxonomy)
3. [Note Template](#3-note-template)
4. [Frontmatter Schema](#4-frontmatter-schema)
5. [Linting Rules](#5-linting-rules)
6. [Authoring Workflow](#6-authoring-workflow)
7. [Obsidian Setup](#7-obsidian-setup)
8. [What Gets Indexed](#8-what-gets-indexed)
9. [Wiki-Link Conventions](#9-wiki-link-conventions)
10. [Examples](#10-examples)

---

## 1. Purpose & Scope

The domain-doc repository is the **curated human-knowledge corpus** that feeds the Engineering Knowledge Layer alongside code repositories. It captures the knowledge that code alone cannot express:

- **Conceptual** — "What is a VPC?", "Why is gradient descent stable?"
- **Architectural patterns** — "How do we apply CQRS in this org?"
- **Tech notes** — vendor-specific behaviors, gotchas, internal practices
- **System overviews** — end-to-end descriptions of large systems
- **Project context** — why a system exists, decision history, links to code

It is **not**:

- A general wiki for product/marketing/legal content
- A team chat log or meeting notes archive
- A duplicate of READMEs in code repositories

**Audience:** AI agents querying via MCP (primary), human contributors browsing in Obsidian (secondary).

---

## 2. Folder Taxonomy

Johnny-Decimal-style numbered folders. Numbers fix sort order; namespace prevents collisions.

```
doc-repo/
├── _assets/                    # images, diagrams (binary, not indexed)
│
├── 00_INBOX/                   # drafts; not indexed, no strict lint
│
├── 10_CONCEPTS/                # theory — definitions and intuitions
│   ├── math/                   #   e.g. derivative.md, eigenvalue.md
│   ├── ai/                     #   e.g. neuron.md, transformer.md
│   ├── cs/                     #   e.g. b-tree.md, raft.md
│   ├── aws/                    #   e.g. vpc.md, iam-policy.md
│   └── systems/                #   e.g. event-sourcing.md, cap-theorem.md
│
├── 20_PATTERNS/                # architectural / design patterns
│                               #   e.g. cqrs.md, saga.md, ports-and-adapters.md
│
├── 30_TECH/                    # concrete technologies / services
│   ├── aws/                    #   e.g. dynamodb-pricing.md, lambda-cold-start.md
│   ├── kubernetes/             #   e.g. ingress-nginx.md, pdb.md
│   ├── cloud/                  #   e.g. gcp-vs-aws.md
│   └── networking/             #   e.g. mtls.md, http2-streams.md
│
├── 40_SYSTEMS/                 # large end-to-end systems
│                               #   e.g. order-fulfillment-pipeline.md
│
├── 50_PROJECTS/                # practical implementations — link to code repos
│                               #   e.g. engineering-knowledge-layer.md
│
├── 90_META/
│   ├── templates/              # note templates (not indexed)
│   │   └── note.md
│   └── schemas/                # JSON schemas (not indexed)
│       └── frontmatter.schema.json
│
├── .obsidian/                  # vault config (not indexed)
└── README.md
```

**Folder semantics:**

| Folder | What goes there | What does NOT |
|---|---|---|
| `10_CONCEPTS/` | Theoretical, definitional, language-independent | Vendor-specific behavior (→ `30_TECH/`) |
| `20_PATTERNS/` | Reusable architectural patterns | Concrete implementations (→ `50_PROJECTS/`) |
| `30_TECH/` | Specific services, products, libraries | Concepts they implement (→ `10_CONCEPTS/`) |
| `40_SYSTEMS/` | Large multi-component systems | Single services (→ `50_PROJECTS/`) |
| `50_PROJECTS/` | This-org projects, link to code | Theoretical descriptions (→ other folders) |
| `00_INBOX/` | Drafts, unsorted thoughts | Anything ready to be discoverable |
| `90_META/` | Templates, schemas, governance | Domain content |

**Moving notes:** When a note is ready, move it out of `00_INBOX/` into the correct folder. The linter then enforces strict rules; in `00_INBOX/` it only enforces "is valid markdown".

---

## 3. Note Template

Located at `90_META/templates/note.md`. New notes copy this and fill in.

```markdown
---
id: unique-id                                  # autogen on first commit; <folder-ns>-<slug>
title: Note Title
type: concept | tech | pattern | system | project
domain: math | ai | aws | cs | systems | cloud | kubernetes | networking
subdomain: optional
language: en | uk | mixed
tags: []
difficulty: beginner | intermediate | advanced
created: {{date}}
updated: {{date}}
version: 1
chunk_strategy: headings
embedding_priority: high | normal | low
---

# Title

## Definition
Short precise definition (1–3 sentences).

---

## Mental Model
Simple intuition or analogy.

---

## Core Concepts
- Concept 1
- Concept 2
- Concept 3

---

## How It Works (if applicable)
Step-by-step explanation.

---

## Structure / Architecture (if applicable)
Diagram or schema.

---

## Use Cases
- Use case 1
- Use case 2

---

## Limitations / Trade-offs
- Limitation 1
- Limitation 2

---

## Related Concepts
[[related-note-1]]
[[related-note-2]]

---

## Summary
One clear anchor sentence.
```

**Section requirements:**

- **Required for promotion out of `00_INBOX/`:** at least one of `## Definition` or `## Summary` (loose lint, warning on miss).
- **Strongly recommended for `type: concept`:** `## Related Concepts` section with at least one `[[link]]`.
- **`## Structure / Architecture` and `## How It Works`** are marked "if applicable" — skip without warning if not relevant.

---

## 4. Frontmatter Schema

Authoritative schema lives at `90_META/schemas/frontmatter.schema.json`. The linter enforces it strictly. Below is the human-readable summary.

| Field | Type | Required | Values / Format | Notes |
|---|---|---|---|---|
| `id` | string | ✅ | Lowercase kebab-case; default `<folder-ns>-<title-slug>` (e.g., `concepts-aws-vpc`). Autogen by linter if missing; human override allowed | **Must be unique across entire repo** |
| `title` | string | ✅ | Free text | Must equal H1 of body |
| `type` | enum | ✅ | `concept` \| `tech` \| `pattern` \| `system` \| `project` | Drives `doc_type` column |
| `domain` | enum | ✅ | `math` \| `ai` \| `aws` \| `cs` \| `systems` \| `cloud` \| `kubernetes` \| `networking` | Add new values via PR to schema |
| `subdomain` | string | ❌ | Free text | Free-form refinement |
| `language` | enum | ✅ | `en` \| `uk` \| `mixed` | Used for tsvector and analytics |
| `tags` | string[] | ❌ | Lowercase kebab-case | Array indexed in Postgres |
| `difficulty` | enum | ❌ | `beginner` \| `intermediate` \| `advanced` | Optional reader hint |
| `created` | ISO date | ✅ (auto) | `YYYY-MM-DD` | Auto-stamped on file creation by linter |
| `updated` | ISO date | ✅ (auto) | `YYYY-MM-DD` | Auto-stamped on file modification by linter |
| `version` | int | ✅ (auto) | ≥ 1 | Auto-incremented on substantive change |
| `chunk_strategy` | enum | ❌ | `headings` \| `paragraph` | Default `headings`; use `paragraph` for very short notes |
| `embedding_priority` | enum | ❌ | `high` \| `normal` \| `low` | Default `normal`. **Acts as score multiplier in MCP**: high=1.2, normal=1.0, low=0.8 |

**`embedding_priority` guidance:**

- `high` — foundational concepts that should win against marginally-better matches (e.g. canonical definitions, org-wide patterns)
- `normal` — default, no preference
- `low` — context-only notes you want to be findable but rarely surfaced first (e.g. deprecated approaches, historical notes)

---

## 5. Linting Rules

The linter runs as both a **pre-commit hook** (fast, local) and a **CI check** (authoritative, blocks merge). It has two severity levels.

### Strict (CI blocks merge)

1. **Frontmatter validates against JSON Schema** (all required fields present, enums valid)
2. **`id` is unique** across the entire repo
3. **Filename matches `<id>.md`** exactly (or autogen `id` from filename if missing)
4. **All `[[link]]` targets resolve** — target is either:
   - Another note's frontmatter `id` (preferred), or
   - Another note's filename without `.md`
   - Broken links block merge
5. **H1 matches frontmatter `title`** (case-sensitive)
6. **`type: project` notes contain at least one external link or `[[code-repo:*]]` reference** (prevents drift from code; see §9)
7. **No secrets** — runs gitleaks/trufflehog over the file content

### Loose (warning, does NOT block)

1. **At least one of `## Definition` or `## Summary` present** (for notes outside `00_INBOX/`)
2. **Body length > 100 characters** (excluding frontmatter)
3. **`type: concept` notes have `## Related Concepts` with ≥1 link**
4. **`tags` array non-empty**
5. **`updated` is within 365 days** (stale-note warning)

### Behavior in `00_INBOX/`

- Strict rules **1, 2, 3, 7 still apply** (schema, uniqueness, filename, secrets)
- Strict rules **4, 5, 6 deferred** until promotion (links may be unresolved, no H1 requirement)
- All loose rules suppressed

### Auto-fixes (applied by linter on commit)

- `id` autogenerated from `<folder-namespace>-<slugified-title>` if missing
- `created` stamped to today's date if missing
- `updated` stamped to today's date if file modified
- `version` incremented on substantive content change (heuristic: > 20% diff)

---

## 6. Authoring Workflow

### New note

1. Create in Obsidian (or any editor) from `90_META/templates/note.md` → save to `00_INBOX/`
2. Fill in `title`, body. Other fields optional in INBOX.
3. Commit. Linter autogens `id`, `created`, stamps `updated`, runs secrets scan.

### Promote from INBOX

1. Move file to correct folder (`10_CONCEPTS/aws/`, `20_PATTERNS/`, etc.)
2. Complete required frontmatter fields (`type`, `domain`, `language`, etc.)
3. Add at least `## Definition` or `## Summary`
4. Add `[[links]]` to related notes
5. Commit. Linter now applies **strict** rules. Fix any failures.

### Update existing note

1. Edit content.
2. Commit. Linter bumps `updated`; bumps `version` if change is substantive.

### Delete

1. `git rm <file>`. Linter checks no other notes link to this `id` — if they do, fail until incoming links are fixed.

---

## 7. Obsidian Setup

The repo is designed to open as an Obsidian vault directly. Suggested `.obsidian/` settings (committed to repo):

- **Templates folder:** `90_META/templates`
- **Default new-note location:** `00_INBOX/`
- **Wiki-link format:** **shortest path when possible** — Obsidian default, matches linter's `id`-or-filename resolution
- **Graph view:** enabled, color by folder
- **Recommended plugins** (documented in repo README, not auto-installed):
  - `templater` — variable substitution in templates (`{{date}}` etc.)
  - `dataview` — query notes by frontmatter (e.g., "all concepts I haven't touched in 6 months")
  - `obsidian-git` — commit from within Obsidian

**Obsidian features the indexer handles:**

- `[[link]]` and `[[link|alias]]` — extracted to `note_links` table
- `![[embed]]` — expanded inline at index time (max depth 2)
- Callouts `> [!note]` — normalized to plain blockquotes
- `%% comments %%` — stripped before chunking
- Internal anchors (`[[note#heading]]`) — chunk-level link if the heading resolves

---

## 8. What Gets Indexed

| Path | Indexed? | Notes |
|---|---|---|
| `10_CONCEPTS/**/*.md` | ✅ | Main content |
| `20_PATTERNS/*.md` | ✅ | Main content |
| `30_TECH/**/*.md` | ✅ | Main content |
| `40_SYSTEMS/*.md` | ✅ | Main content |
| `50_PROJECTS/*.md` | ✅ | Main content |
| `00_INBOX/**` | ❌ | Drafts; promote out to index |
| `_assets/**` | ❌ | Binary (images, PDFs) |
| `90_META/templates/**` | ❌ | Template boilerplate |
| `90_META/schemas/**` | ❌ | JSON Schema, not content |
| `.obsidian/**` | ❌ | Vault config |
| `README.md` | ❌ | Repo-level meta |
| `**/.git/**` | ❌ | Standard skip |

This list is mirrored in [ARCHITECTURE.md §3.2 doc_repo_specific skip rules](./ARCHITECTURE.md#doc-chunking-strategy). If they diverge, **this document is authoritative**.

---

## 9. Wiki-Link Conventions

Wiki-links serve three roles: human navigation in Obsidian, machine-readable knowledge graph, retrieval-time graph expansion.

### Syntax

| Form | Meaning | Resolution |
|---|---|---|
| `[[note-id]]` | Link by stable `id` | **Preferred** — resilient to renames |
| `[[Note Title]]` | Link by filename without `.md` | Allowed; linter requires unique filename match |
| `[[note-id\|display text]]` | Link with display alias | Alias stored in `note_links.alias` |
| `[[note-id#heading]]` | Link to a section | Resolves to the chunk containing that heading |
| `![[note-id]]` | Embed (inline expansion) | Indexer expands at chunk-time, max depth 2 |
| `[[code-repo:<repo-name>]]` | **Custom**: link to a code repository | Used by `50_PROJECTS/*` to satisfy the "no drift" lint |

### Rules

1. **Prefer `id` over filename** — filenames can collide across folders; `id` is repo-unique.
2. **Every `[[]]` target must resolve** — strict lint, blocks merge.
3. **Cycles in `![[embed]]` are forbidden** — linter detects and rejects.
4. **`[[code-repo:*]]` links satisfy the `type: project` link requirement** — the target is not validated against an existing note; it's a structured reference to a code repo.

### Graph expansion at retrieval

When MCP query has `expand_links: true`, the retrieval pipeline:

1. Runs normal search, gets top-K chunks
2. For each result of `source_kind=doc`, collects `dst_doc_id` from `note_links`
3. Fetches the top chunk (by `embedding_priority`, then most-recent) for each distinct `dst_doc_id`
4. Appends to results marked `via: "link_from:<src_doc_id>"`

This is a cheap and explainable way to surface "context the author considered related" without re-running retrieval.

---

## 10. Examples

### 10.1 Concept note — `10_CONCEPTS/aws/vpc.md`

```markdown
---
id: concepts-aws-vpc
title: VPC (Virtual Private Cloud)
type: concept
domain: aws
subdomain: networking
language: en
tags: [networking, isolation, foundational]
difficulty: beginner
created: 2026-05-11
updated: 2026-05-11
version: 1
chunk_strategy: headings
embedding_priority: high
---

# VPC (Virtual Private Cloud)

## Definition
A logically isolated virtual network within AWS where you control IP address ranges, subnets, route tables, and gateways. Resources launched in a VPC are not reachable from the public internet unless explicitly exposed.

---

## Mental Model
Think of a VPC as your own private LAN inside AWS — same concept as a colo cage with your own switch, but software-defined and per-region.

---

## Core Concepts
- **CIDR block** — IPv4/IPv6 address range owned by the VPC
- **Subnets** — slices of the CIDR, each bound to a single AZ
- **Route tables** — per-subnet rules for where traffic goes
- **Internet Gateway** — attaches the VPC to the public internet (1 per VPC)
- **NAT Gateway** — outbound-only internet for private subnets

---

## Structure / Architecture
```
VPC (10.0.0.0/16)
├── Public subnet  10.0.1.0/24  (AZ-a) → IGW
├── Public subnet  10.0.2.0/24  (AZ-b) → IGW
├── Private subnet 10.0.10.0/24 (AZ-a) → NAT
└── Private subnet 10.0.11.0/24 (AZ-b) → NAT
```

---

## Use Cases
- Multi-tier app: web (public) + app (private) + db (private, no internet)
- Hybrid: VPN/Direct Connect from on-prem into private subnet
- Isolation: per-team or per-env VPCs sharing nothing

---

## Limitations / Trade-offs
- Quota: 5 VPCs per region by default (raisable)
- CIDR cannot overlap with peered VPCs
- NAT Gateway is per-AZ, costs money + bandwidth

---

## Related Concepts
[[concepts-aws-subnet]]
[[concepts-aws-iam-policy]]
[[concepts-networking-cidr]]
[[patterns-multi-az]]

---

## Summary
A VPC is a private, software-defined network you fully control inside AWS, the foundation under nearly every other AWS networking primitive.
```

### 10.2 Pattern note — `20_PATTERNS/cqrs.md`

```markdown
---
id: patterns-cqrs
title: CQRS (Command-Query Responsibility Segregation)
type: pattern
domain: systems
language: en
tags: [architecture, ddd, eventual-consistency]
difficulty: intermediate
created: 2026-05-11
updated: 2026-05-11
version: 1
chunk_strategy: headings
embedding_priority: high
---

# CQRS (Command-Query Responsibility Segregation)

## Definition
An architectural pattern that separates write operations (commands) from read operations (queries) into distinct models, often backed by different data stores optimized for each path.

---

## Mental Model
One database for "I'm changing things" (commands), a different shape for "I'm asking things" (queries). The system propagates changes from write-side to read-side, often asynchronously.

---

## How It Works
1. Commands hit the write model (often normalized, transactional)
2. Write model emits events on state change
3. Read model(s) subscribe and project events into query-optimized shapes
4. Queries hit read models directly, never the write store
5. Read consistency is eventual; clients tolerate or accept staleness

---

## Use Cases
- Read-heavy systems with complex queries that hurt the write store
- Audit-heavy domains where event log is required regardless
- Systems with very different read and write scaling profiles

---

## Limitations / Trade-offs
- **Complexity tax** — two models to maintain, sync to monitor
- **Eventual consistency** — read after write is not immediate
- **Operational surface** — projection lag, replay tooling, schema drift

Don't use CQRS just because it sounds sophisticated. Most CRUD apps don't need it.

---

## Related Concepts
[[concepts-systems-event-sourcing]]
[[patterns-saga]]
[[concepts-systems-eventual-consistency]]

---

## Summary
CQRS splits the data model along the read/write axis — powerful when read and write workloads diverge, costly when they don't.
```

### 10.3 Project note — `50_PROJECTS/engineering-knowledge-layer.md`

```markdown
---
id: projects-engineering-knowledge-layer
title: Engineering Knowledge Layer
type: project
domain: systems
language: en
tags: [internal, rag, mcp, embeddings]
difficulty: intermediate
created: 2026-05-11
updated: 2026-05-11
version: 1
chunk_strategy: headings
embedding_priority: normal
---

# Engineering Knowledge Layer

## Definition
Internal retrieval service: turns GitLab code and doc repos into an embedding-indexed knowledge store queryable by AI agents via MCP. Postgres + pgvector for storage; thin MCP retrieval, no LLM reasoning.

---

## Architecture (see code repo for authoritative version)
[[code-repo:engineering-knowledge-layer]] — full ARCHITECTURE.md lives there. This note exists only to:
- describe the project at a level useful for cross-team agents
- link to related domain notes
- track decisions outside the code

---

## Use Cases
- Agents asking "where is this concept defined in our codebase"
- IDE assistants pulling org-specific context (e.g. "how do we handle CQRS here")
- Onboarding bots answering "what does service X do"

---

## Related Concepts
[[patterns-cqrs]]
[[concepts-systems-rag]]
[[concepts-ai-embedding]]
[[concepts-aws-vpc]]

---

## Summary
The retrieval substrate that gives AI agents access to this org's code and documented domain knowledge through a single MCP endpoint.
```

---

## Appendix: Quick Reference

| Need to do… | Where |
|---|---|
| Create a new note | `90_META/templates/note.md` |
| See full frontmatter rules | §4 above |
| Understand what fails CI | §5 strict rules |
| Promote a draft | §6 promote step |
| Add a link to a code repo | `[[code-repo:<name>]]` in `50_PROJECTS/*` |
| Boost a note's ranking | `embedding_priority: high` in frontmatter |
| See what gets indexed | §8 table |
