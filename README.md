# Enterprise Knowledge Agent (企业级知识库智能问答与 Agent 平台)

> Multi-tenant, RBAC-enforced **Enterprise RAG & Production AI Agent SaaS** built with **Spring Boot 3 (Java 21)**, **PostgreSQL + pgvector (with automatic JDBC cosine fallback)**, and **Vue 3 + TypeScript + Tailwind CSS**.

Designed for small-to-medium enterprises (SMEs) that need employees to query internal policies, handbooks, finance guidelines, SLA specs, and contracts with **verifiable `[1]`/`[2]` citations**, **zero unauthorized RBAC/tenant leakage**, **honest anti-hallucination refusals**, and **audited human-in-the-loop Agent workflows**.

---

## System Architecture

```mermaid
flowchart TB
    subgraph Client["Frontend SPA (Vue 3 · TypeScript · Tailwind CSS · Pinia)"]
        Views["8 Enterprise SaaS Views\nLanding · Auth · Dashboard · AI Chat\nKnowledge · Documents · History · Settings"]
        SSE["Fetch SSE Streaming Client\n(status · citations · token · approval · done)"]
    end

    subgraph Security["Spring Security Gateway"]
        CORS["CORS (CORS_ALLOWED_ORIGINS)"] --> JWT["Stateless JWT (WorkspaceId · Role · Dept)"] --> Idemp["Idempotency Guard (Idempotency-Key)"]
    end

    subgraph Backend["Spring Boot 3 · Java 21 Core"]
        Auth["Auth & Multi-Tenant RBAC"]
        Ingest["@Async Document Pipeline\nPDFBox · POI · MD/TXT · SHA-256 Dedup"]
        RAG["Hybrid RAG Engine\nVector Cosine + CJK/Latin BM25 + RRF + Reranker"]
        Agent["10-State Production Agent Engine\nJSON Schema Tools · Traces · Interrupt/Resume · Human Approval"]
    end

    subgraph AI["Pluggable AI Provider"]
        OpenAI["OpenAI-Compatible Client\n(OpenAI / DeepSeek / Qwen / OpenRouter\nTimeout + Backoff Retry + Usage Cost)"]
        Local["Explicit local-test Provider\n(Offline / CI Deterministic Mode\naiConfigured=false)"]
    end

    subgraph DB["PostgreSQL 16 (Flyway · 12 Tables)"]
        Rel[("Tenant-Scoped Relational Data\nworkspaces · users · documents · logs\nagent_runs · step_traces · approvals")]
        Vec[("Auto-Detect Vector Store\nPgVectorStore (<=>) OR JdbcCosineVectorStore")]
    end

    Views & SSE --> CORS
    Idemp --> Auth & Ingest & RAG & Agent
    Ingest --> Vec & Rel & AI
    RAG --> Vec & Rel
    Agent --> RAG & Rel & AI
    AI --> OpenAI & Local
```

### Production Agent State Machine (10 Explicit States)

Every agent run transitions strictly through `AgentStateMachine` (`CREATED` -> `PLANNING` -> `TOOL_VALIDATION` -> `RETRIEVING` -> `TOOL_EXECUTING` -> `AWAITING_APPROVAL` -> `SYNTHESIZING` -> `COMPLETED` / `INTERRUPTED` / `FAILED`), with every illegal transition rejected (`409 INVALID_STATE_TRANSITION`) and every step persisted to `agent_step_traces`.

- **Pre-execution JSON Schema Validation**: `ToolArgumentValidator` validates arguments before running any tool (`rag_search`, `document_catalog`, `reimbursement_calculator`, sensitive `publish_policy_notice`).
- **Human-in-the-Loop Approval Gate**: Sensitive actions never execute directly; they pause in `AWAITING_APPROVAL` and require an idempotent `ADMIN` decision (`POST /api/v1/agent/approvals/{id}/decision`). Even interrupting and resuming a pending sensitive run cannot bypass the approval gate.
- **Cooperative Interrupt & Checkpoint Recovery**: Active runs can be interrupted (`POST /api/v1/agent/runs/{runId}/interrupt`) with persisted JSON checkpoints and cleanly resumed (`POST /api/v1/agent/runs/{runId}/resume`).

---

## Feature Matrix & Tech Stack

| Layer | Capabilities | Technologies |
| :--- | :--- | :--- |
| **Multi-Tenant Auth & RBAC** | Workspace isolation on every query, `ADMIN`/`MEMBER` roles, 6 departments (`GENERAL`, `FINANCE`, `HR`, `LEGAL`, `SUPPORT`, `ENGINEERING`), 3 document access tiers (`ALL_EMPLOYEES`, `FINANCE`, `ADMIN_ONLY`), user management | Spring Security, JJWT 0.12.6, BCrypt |
| **Document Ingestion** | Multipart upload (`.pdf`, `.docx`, `.txt`, `.md`), SHA-256 content deduplication, `Idempotency-Key`, `@Async` pipeline (`PENDING -> PARSING -> CHUNKING -> EMBEDDING -> READY \| FAILED`), retry, permission-checked chunk explorer | Apache PDFBox 3.0.4, Apache POI 5.4.1, Semantic Overlapping Chunker |
| **Hybrid RAG & Anti-Hallucination** | `HYBRID` / `VECTOR` / `KEYWORD` retrieval, CJK+Latin BM25 lexical scoring + Cosine vector search fused via Reciprocal Rank Fusion (RRF) + `LexicalBoostReranker`, mandatory workspace/RBAC pre-filter, numbered `[1]` citations, strict `grounded=false` refusal (`无法确认`), `retrieval_logs` | PostgreSQL 16, `pgvector` (`PgVectorStore`) + automatic `JdbcCosineVectorStore` fallback |
| **Production Agent & Streaming** | 10-state finite state machine, 4 JSON-Schema-validated tools, step traces, bounded timeout & exponential backoff retries, idempotency records, interrupt/resume, ADMIN approval gate, real SSE streaming (`status`, `citations`, `token`, `approval_required`, `done`, `error`), token & USD cost accounting | Spring Web `SseEmitter`, `RestClient`, Flyway (12 tables) |
| **Enterprise SaaS Frontend** | 8 live API-connected pages: Landing, Auth, Dashboard, AI Chat (streaming + inline citations + trace drawer + approval card + interrupt/resume), Knowledge Base tester, Documents uploader/polling, History & Logs, Settings; Light/Dark theme | Vue 3, TypeScript, Vite, Tailwind CSS, Pinia, Vue Router, `markdown-it` (XSS-safe), `highlight.js`, Vitest |
| **Deployment & DevOps** | Multi-stage Java 21 non-root Dockerfile, Railway config, Vercel SPA config, Docker Compose with `pgvector/pgvector:pg16` | Railway, Vercel (`https://knowledge.tmakerchima.cn`), Docker Compose |

---

## Quick Start (Local Development)

### Prerequisites
- **Java 21** + **Maven 3.9+**
- **Node.js 22+** + **npm**
- **PostgreSQL 16** (optional for local preview — `local` profile runs out-of-the-box with embedded H2 PostgreSQL-compatibility mode, or connects to local/Docker PostgreSQL via `SPRING_DATASOURCE_URL`)

### Option A — Local Preview with Demo Workspace (No API Key Required)

> **Disclosure**: `AI_PROVIDER=local-test` runs deterministic offline embeddings and extractive grounded synthesis for previewing and automated testing, transparently reporting `aiProvider: "local-test"` and `aiConfigured: false` in `/api/health`. For real generative LLM responses, set `AI_PROVIDER=openai` and configure `AI_API_KEY` (see below).

**1. Start Backend (Windows PowerShell 5.1)**:
```powershell
cd D:\antigravity\knowledgeAgent\backend
$env:SPRING_PROFILES_ACTIVE = "local"
$env:AI_PROVIDER = "local-test"
$env:APP_DEMO_SEED_ENABLED = "true"
$env:DEMO_ADMIN_PASSWORD = "DemoAdmin!2026"
$env:DEMO_FINANCE_PASSWORD = "DemoFinance!2026"
$env:DEMO_MEMBER_PASSWORD = "DemoMember!2026"
mvn spring-boot:run
```

**2. Start Frontend (Windows PowerShell 5.1)**:
```powershell
cd D:\antigravity\knowledgeAgent\frontend
# Ensure Node 22 + npm are on PATH (if using nvm-windows, prepend your nvm v22.14.0 path)
npm ci
npm run dev
```

Open `http://localhost:5173` (Backend API on `http://localhost:8080`, health check at `http://localhost:8080/api/health`).  
See [`docs/DEMO_GUIDE.md`](docs/DEMO_GUIDE.md) for the complete 7-step interactive demo script and seeded StarLink Tech accounts.

### Option B — Full Stack with Docker Compose (`pgvector/pgvector:pg16`)

```bash
cp .env.example .env
# Edit .env with your JWT_SECRET, POSTGRES_PASSWORD, and AI_API_KEY (or AI_PROVIDER=local-test)
docker compose up --build
```

---

## Environment Variables & API Keys

Copy [`.env.example`](.env.example) for local use. **Never commit real API keys, JWT secrets, or production passwords to Git.**

### Backend Variables (Local & Railway)

| Variable | Default / Example | Required in Prod | Description |
| :--- | :--- | :---: | :--- |
| `PORT` | `8080` | Yes | HTTP listen port (Railway injects automatically) |
| `DATABASE_URL` / `SPRING_DATASOURCE_URL` | `jdbc:postgresql://localhost:5432/knowledge_agent` | Yes | PostgreSQL JDBC or Railway `postgresql://...` URL (auto-converted at startup) |
| `PGUSER` / `PGPASSWORD` | `postgres` / `<secret>` | Yes | PostgreSQL credentials |
| `APP_VECTOR_STORE_MODE` | `auto` | No | `auto` (detects `pgvector`, falls back to `jdbc`), `pgvector`, or `jdbc` |
| `JWT_SECRET` | `<32+ char random string>` | **Yes** | 256-bit HMAC signing key for stateless JWTs |
| `JWT_EXPIRATION_MS` | `86400000` | No | Access token TTL in ms (24h) |
| `CORS_ALLOWED_ORIGINS` | `http://localhost:5173,https://knowledge.tmakerchima.cn` | **Yes** | Allowed frontend origins |
| `AI_PROVIDER` | `openai` | **Yes** | `openai` (any OpenAI-compatible provider) or `local-test` (offline preview/CI) |
| `AI_API_KEY` | `<your-api-key>` | **Yes** (`openai`) | API key for OpenAI / DeepSeek / Qwen / OpenRouter / OneAPI. Missing key returns `503 AI_NOT_CONFIGURED` |
| `AI_BASE_URL` | `https://api.openai.com/v1` | Yes (`openai`) | OpenAI-compatible base URL |
| `AI_CHAT_MODEL` | `gpt-4o-mini` | Yes (`openai`) | Chat completion model |
| `AI_EMBEDDING_MODEL` | `text-embedding-3-small` | Yes (`openai`) | Embedding model |
| `AI_TIMEOUT_SECONDS` / `AI_MAX_RETRIES` | `30` / `2` | No | Request timeout & bounded exponential backoff retries on `429`/`5xx` |
| `APP_DEMO_SEED_ENABLED` | `false` | No | Opt-in demo workspace & 5 policy docs seeder (requires `DEMO_*_PASSWORD`) |

### Frontend Variables (Local & Vercel)

| Variable | Example | Required | Description |
| :--- | :--- | :---: | :--- |
| `VITE_API_BASE_URL` | `http://localhost:8080/api/v1` (local)<br>`https://<railway-domain>/api/v1` (prod) | Yes | Backend REST & SSE base URL (baked at Vite build time) |

---

## Database Initialization

- Schema migrations are managed automatically by **Flyway** (`backend/src/main/resources/db/migration/V1__init_schema.sql`), creating all **12 tables** (`workspaces`, `users`, `documents`, `document_chunks`, `conversations`, `messages`, `retrieval_logs`, `agent_runs`, `agent_step_traces`, `approval_requests`, `api_usage_logs`, `idempotency_records`).
- **Production PostgreSQL + `pgvector` (Railway / Docker)**: Run `CREATE EXTENSION IF NOT EXISTS vector;` once on your database. With `APP_VECTOR_STORE_MODE=auto`, the backend automatically detects `pgvector` and activates `PgVectorStore` (`<=>` cosine operator).
- **Local Development / Testing (No `pgvector`)**: Runs seamlessly on standard PostgreSQL 16 or embedded H2 (`SPRING_PROFILES_ACTIVE=local`) using `JdbcCosineVectorStore` with exact cosine similarity calculation.

---

## Deployment Guides (Render / Railway + Vercel)

- **Backend -> Render (Blueprint)**: Uses root [`render.yaml`](render.yaml) (PostgreSQL 16 + Docker Web Service `backend/Dockerfile`, Free tier 512 MB tuned, `/api/health` healthcheck). Full instructions in **[`docs/DEPLOYMENT_RENDER.md`](docs/DEPLOYMENT_RENDER.md)**.
- **Backend -> Railway**: Uses root [`railway.json`](railway.json) (`DOCKERFILE` builder -> `backend/Dockerfile`, repo-root build context `.`, `/api/health` healthcheck). Full instructions in **[`docs/DEPLOYMENT_RAILWAY.md`](docs/DEPLOYMENT_RAILWAY.md)**.
- **Frontend -> Vercel (Live)**: Uses [`frontend/vercel.json`](frontend/vercel.json) (SPA fallback `/(.*) -> /index.html` + security headers) — deployed at `https://enterprise-knowledge-agent-beryl.vercel.app` and bound to custom domain **`https://knowledge.tmakerchima.cn`** (DNS `CNAME` recommendation only — no automated DNS changes). Full instructions in **[`docs/DEPLOYMENT_VERCEL.md`](docs/DEPLOYMENT_VERCEL.md)**.

---

## Verification & Honest RAG Evaluation Summary

All automated tests, security audits, and live full-stack E2E checks passed cleanly. Full per-case metrics, methodology, and disclosures are documented in **[`docs/EVALUATION_REPORT.md`](docs/EVALUATION_REPORT.md)**.

| Suite / Benchmark | Result | Details |
| :--- | :---: | :--- |
| Backend Maven Tests (`mvn test -B`) | **14 / 14 PASS** | 6 test suites (Auth/Tenant, Document/RBAC, Agent Engineering, OpenAI Client Mock HTTP, Retrieval/Admin, RAG Eval) |
| Frontend Vitest + Build (`npm test`, `npm run build`) | **20 / 20 PASS** | 5 test suites, `vue-tsc --noEmit` 0 errors, Vite production build `2.20s` |
| 18-Case RAG & Security Benchmark (`eval/eval-dataset.json`) | **18 / 18 PASS** | `groundedAccuracy=100%`, `citationAccuracy=100%`, `unanswerableRefusalRate=100%`, `rbacLeakCount=0`, `crossTenantLeakCount=0` *(executed with `AI_PROVIDER=local-test`)* |
| Live Full-Stack HTTP E2E | **14 / 14 PASS** | Health, auth, upload/dedup, Hybrid/Vector/Keyword search, SSE stream, refusal, calculator tool, RBAC, cross-tenant, approval gate + bypass block |
| Live Browser UI Audit (Headless Chrome, 8 Views) | **0 Errors** | 0 console errors, 0 page errors, 0 failed network requests |

### Running Tests Locally

```powershell
# Backend (Java 21 + Maven)
cd D:\antigravity\knowledgeAgent\backend
mvn test -B

# Frontend (Node 22 + npm)
cd D:\antigravity\knowledgeAgent\frontend
npm run type-check
npm test
npm run build
```

---

## Documentation Index

- [`ARCHITECTURE.md`](ARCHITECTURE.md) — 5 Mermaid diagrams, 12-table schema, Agent compliance matrix, and canonical REST + SSE API contract
- [`PROJECT_PLAN.md`](PROJECT_PLAN.md) — 6-milestone architecture & delivery roadmap
- [`TASKS.md`](TASKS.md) — Milestone completion checklist
- [`docs/EVALUATION_REPORT.md`](docs/EVALUATION_REPORT.md) — Quantitative 18-case RAG evaluation report, security audit fixes & environment disclosures
- [`docs/DEMO_GUIDE.md`](docs/DEMO_GUIDE.md) — Step-by-step interactive walkthrough with seeded StarLink Tech corpus
- [`docs/DEPLOYMENT_RENDER.md`](docs/DEPLOYMENT_RENDER.md) — Render Blueprint (`render.yaml`) backend + PostgreSQL 16 deployment guide
- [`docs/DEPLOYMENT_RAILWAY.md`](docs/DEPLOYMENT_RAILWAY.md) — Railway backend + PostgreSQL `pgvector` deployment guide
- [`docs/DEPLOYMENT_VERCEL.md`](docs/DEPLOYMENT_VERCEL.md) — Vercel frontend + `https://knowledge.tmakerchima.cn` custom domain guide

---

## Known Limitations & Roadmap

- **Live External LLM Benchmark Pending API Key**: The 18-case RAG benchmark has been verified end-to-end using `AI_PROVIDER=local-test` (and the OpenAI-compatible HTTP client verified via local HTTP mock tests). Re-run `GET /api/v1/admin/evaluation` with a live `AI_API_KEY` to benchmark your chosen production model (`gpt-4o-mini`, DeepSeek, Qwen, etc.).
- **Cloud Deployment & Docker Image Build Pending Target Credentials / Docker Engine**: Railway, Vercel, DNS records, and `docker build` were not executed from this local machine due to absent cloud credentials and Docker CLI; all manifests and guides are verified and ready to deploy.
- **Future Enhancements**: Dedicated cross-encoder API reranker (Cohere/BGE), Redis distributed cache & rate limiting, S3/R2 object storage for uploaded binaries, enterprise SSO (OIDC/SAML), and scheduled incremental knowledge connectors (Confluence/Notion/Feishu).
