# Enterprise Knowledge Agent (企业级知识库智能问答与 Agent 平台)

> Multi-tenant, RBAC-enforced **Enterprise RAG & Production AI Agent SaaS** built with **Spring Boot 3 (Java 21)**, **PostgreSQL + pgvector (with automatic JDBC cosine fallback)**, and **Vue 3 + TypeScript + Tailwind CSS**.

Designed for small-to-medium enterprises (SMEs) that need employees to query internal policies, handbooks, finance guidelines, SLA specs, and contracts with **verifiable `[1]`/`[2]` citations**, **zero unauthorized RBAC/tenant leakage**, **honest anti-hallucination refusals**, and **audited human-in-the-loop Agent workflows**.

> **新手友好导读（12 岁也能秒懂）**：第一次接触 RAG、向量检索、RRF、状态机、JWT、多租户隔离等专业名词？先看这份 3 分钟速览手册 -> **[`docs/GLOSSARY_FOR_BEGINNERS.md`](docs/GLOSSARY_FOR_BEGINNERS.md)**！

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
| **Multi-Tenant Auth & RBAC** | Strict workspace isolation on every query (12 independent enterprise tenants), 3 roles (`GLOBAL_ADMIN`, `ADMIN`, `MEMBER`), 6 departments (`GENERAL`, `FINANCE`, `HR`, `LEGAL`, `SUPPORT`, `ENGINEERING`), 3 document access tiers (`ALL_EMPLOYEES`, `FINANCE`, `ADMIN_ONLY`), cross-tenant Global Admin view & privilege-escalation guards | Spring Security, JJWT 0.12.6, BCrypt |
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
| `AI_PROVIDER` | `auto` | **Yes** | `auto` (activates live OpenAI-compatible chat when `AI_API_KEY` is set, else `local-test`), `openai` (strict 503 if blank), or `local-test` |
| `AI_EMBEDDING_PROVIDER` | `local-test` | No | `auto`, `openai`, or `local-test` (use `local-test` with DeepSeek, which omits `/v1/embeddings`) |
| `AI_API_KEY` | `<your-api-key>` | **Yes** (live LLM) | API key for DeepSeek / OpenAI / Qwen / OpenRouter / OneAPI (never commit to Git) |
| `AI_BASE_URL` | `https://api.deepseek.com/v1` | Yes (live LLM) | OpenAI-compatible base URL |
| `AI_CHAT_MODEL` | `deepseek-flash` | Yes (live LLM) | Chat completion model |
| `AI_EMBEDDING_MODEL` | `text-embedding-3-small` | No | Embedding model (used when `AI_EMBEDDING_PROVIDER=openai`) |
| `AI_PROMPT_COST_PER_1K` / `AI_COMPLETION_COST_PER_1K` | `0.00014` / `0.00028` | No | Cost estimation rates (USD per 1K tokens) |
| `AI_TIMEOUT_SECONDS` / `AI_MAX_RETRIES` | `30` / `2` | No | Request timeout & bounded exponential backoff retries on `429`/`5xx` |
| `APP_DEMO_SEED_ENABLED` | `false` | No | Opt-in demo workspace & 5 policy docs seeder (requires `DEMO_ADMIN_PASSWORD`; optional `DEMO_GLOBAL_ADMIN_PASSWORD`) |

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

## Real Enterprise Knowledge Corpus (48 Official Handbooks · 2,500+ Chunks)

In addition to the 5 built-in bilingual policy documents in [`demo-docs/`](demo-docs/) (48 chunks), this repository includes a curated, 100% authentic public enterprise corpus in [`corpus/enterprise-public/`](corpus/enterprise-public/) indexed by [`corpus/manifest.json`](corpus/manifest.json) — **48 official corporate handbooks, engineering guides, and business conduct policies** from **11 world-famous companies** totaling **2,503 chunks** (**2,551 chunks** combined with `demo-docs/`):

| Company | Official Source & Public License | Docs | Chunks | Representative Topics |
| :--- | :--- | :---: | :---: | :--- |
| **GitLab Inc.** | Official Team Handbook (`CC BY-SA 4.0`) | 19 | 992 | Values, All-Remote, Travel & Expenses, PTO, Onboarding, Benefits, Security, Procurement, Legal/AI Governance |
| **GitHub Inc.** | Public Policies (`CC BY 4.0`) | 5 | 284 | Anti-Bribery & Gifts, Acceptable Use, SIRT Security, Privacy Statement, Corporate ToS |
| **Microsoft Corporation** | Engineering Playbook (`MIT`) | 5 | 263 | Code Reviews, Threat Modeling, CI/CD, Automated Testing, Agile & Observability |
| **Google LLC** | Official Code of Conduct + Eng Practices (`CC BY 3.0`) | 3 | 251 | Business Conduct, CL Developer Guide, Code Reviewer Guide |
| **PostHog Inc.** | Public Company Handbook (`MIT`) | 5 | 224 | Spending Money & Travel, Compensation & Equity, Onboarding/Time Off, Engineering & Security |
| **Basecamp / 37signals** | Official Employee Handbook (`CC BY 4.0`) | 4 | 206 | Benefits & Vacations, How We Work & IT, Career Titles, Customer Support Standards |
| **Apple Inc.** | Official Business Conduct Policy (Feb 2026 PDF) | 2 | 127 | Workplace/AI/IP, Conflicts of Interest, Gifts & Anti-Bribery |
| **Atlassian Corporation** | Incident Management Handbook | 1 | 53 | Incident Response Roles, Severity & Blameless Postmortems |
| **Amazon.com Inc.** | Official Public Corporate Policies | 2 | 37 | 16 Leadership Principles, Code of Business Conduct & Ethics |
| **Netflix Inc.** | Official Culture Memo | 1 | 35 | Dream Team, People over Process, Keeper Test |
| **Stripe Inc.** | Official Security & Compliance Docs | 1 | 31 | PCI-DSS, TLS/Encryption & Compliance Controls |
| **Total (`corpus/manifest.json`)** | **RBAC: 37 `ALL_EMPLOYEES` · 7 `FINANCE` · 4 `ADMIN_ONLY`** | **48** | **2,503** | **0.98 MB cleaned Markdown · exact official source attribution** |

### 4-Tier Multi-Tenant Demo Accounts (`APP_DEMO_SEED_ENABLED=true`)

| Account Email | Role | Tenant Scope | Accessible Documents |
| :--- | :--- | :--- | :--- |
| `global-admin@knowledge.demo` | `GLOBAL_ADMIN` | Global Platform (all 12 enterprises) | **53 docs / 2,551 chunks** across all 12 independent company workspaces |
| `admin@starlinktech.demo` | `ADMIN` | `星辰智联科技有限公司` ONLY | **5 docs / 48 chunks** (`ALL_EMPLOYEES` + `FINANCE` + `ADMIN_ONLY`; 0 cross-tenant hits) |
| `finance@starlinktech.demo` | `MEMBER` (`FINANCE`) | `星辰智联科技有限公司` ONLY | **4 docs** (`ALL_EMPLOYEES` + `FINANCE`) |
| `member@starlinktech.demo` | `MEMBER` (`ENGINEERING`) | `星辰智联科技有限公司` ONLY | **3 docs** (`ALL_EMPLOYEES` only) |

### Bulk Ingestion via Idempotent Python Uploader

```bash
python scripts/ingest_corpus.py \
  --api-base https://<your-backend-host> \
  --email global-admin@knowledge.demo \
  --password "<GLOBAL_ADMIN_PASSWORD>" \
  --manifest corpus/manifest.json \
  --concurrency 2
```

When authenticated as `GLOBAL_ADMIN`, the script resolves each company's independent enterprise workspace via `GET /api/v1/workspaces` and uploads each handbook with `targetWorkspaceId` (keeping all 11 global enterprises strictly isolated from `星辰智联科技有限公司`), deduplicates by content hash/title, sends deterministic `Idempotency-Key` headers, retries transient `502`/`503`/`504` responses, polls each document to `READY`, and prints final `/api/v1/admin/overview` totals.

---

## Live Cloud Deployment & Guides (Render + Vercel / Railway)

- **Live Production Frontend (Vercel)**: **[`https://knowledge.tmakerchima.cn`](https://knowledge.tmakerchima.cn)** (alias `https://enterprise-knowledge-agent-beryl.vercel.app`) — uses [`frontend/vercel.json`](frontend/vercel.json) SPA fallback & security headers. Guide: **[`docs/DEPLOYMENT_VERCEL.md`](docs/DEPLOYMENT_VERCEL.md)**.
- **Live Production Backend (Render Blueprint + PostgreSQL 16 native `pgvector`)**: `https://enterprise-knowledge-backend-yj4u.onrender.com` (`/api/health` active in `pgvector` mode) — uses root [`render.yaml`](render.yaml) (`backend/Dockerfile`, 512 MB Free tier JVM tuned). Guide: **[`docs/DEPLOYMENT_RENDER.md`](docs/DEPLOYMENT_RENDER.md)**.
- **Alternative Backend Deployment (Railway)**: Uses root [`railway.json`](railway.json) (`DOCKERFILE` builder -> `backend/Dockerfile`, repo-root build context `.`, `/api/health` healthcheck). Guide: **[`docs/DEPLOYMENT_RAILWAY.md`](docs/DEPLOYMENT_RAILWAY.md)**.

---

## Verification & Honest RAG Evaluation Summary

All automated tests, security audits, and live cloud full-stack E2E checks passed cleanly. Full per-case metrics, methodology, and disclosures are documented in **[`docs/EVALUATION_REPORT.md`](docs/EVALUATION_REPORT.md)**.

| Suite / Benchmark | Result | Details |
| :--- | :---: | :--- |
| Backend Maven Tests (`mvn test -B`) | **21 / 21 PASS** | 10 test suites (Auth/Tenant, Document/RBAC, Agent Engineering, OpenAI Client Mock HTTP, DeepSeek Split Chat/Embedding Provider, `GLOBAL_ADMIN` 12-Tenant Isolation & Live Re-homing, Retrieval/Admin, `PgVectorStore` batch/flush unit tests, 2,400-chunk scale benchmark, 18-case RAG Eval) |
| Frontend Vitest + Build (`npm test`, `npm run build`) | **34 / 34 PASS** | 8 test suites, `vue-tsc --noEmit` 0 errors, Vite production build clean |
| 18-Case RAG & Security Benchmark (`eval/eval-dataset.json`) | **18 / 18 PASS** | Verified both locally AND live on Render PostgreSQL 16 native `pgvector`: `groundedAccuracy=100%`, `citationAccuracy=100%`, `unanswerableRefusalRate=100%`, `rbacLeakCount=0`, `crossTenantLeakCount=0` *(executed with `AI_PROVIDER=local-test`)* |
| Live Cloud E2E & Browser UI Audit (`https://knowledge.tmakerchima.cn`) | **0 Errors** | Verified live HTTPS TLS, Render CORS, native `pgvector` `VECTOR`/`HYBRID`/`KEYWORD`, SSE streaming, refusal, RBAC, approval gate, and Headless Chrome across views with 0 console/page/network errors |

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

- [`docs/GLOSSARY_FOR_BEGINNERS.md`](docs/GLOSSARY_FOR_BEGINNERS.md) — 给 12 岁小朋友也能秒懂的项目专业名词手册（20 个核心技术词通俗类比 + 代码直达链接）
- [`ARCHITECTURE.md`](ARCHITECTURE.md) — 5 Mermaid diagrams, 12-table schema, Agent compliance matrix, and canonical REST + SSE API contract
- [`PROJECT_PLAN.md`](PROJECT_PLAN.md) — 6-milestone architecture & delivery roadmap
- [`TASKS.md`](TASKS.md) — Milestone completion checklist
- [`corpus/manifest.json`](corpus/manifest.json) — Metadata manifest for the 48 official public enterprise handbooks (2,503 chunks)
- [`docs/EVALUATION_REPORT.md`](docs/EVALUATION_REPORT.md) — Quantitative 18-case RAG evaluation report, security audit fixes & environment disclosures
- [`docs/DEMO_GUIDE.md`](docs/DEMO_GUIDE.md) — Step-by-step interactive walkthrough with seeded StarLink Tech corpus
- [`docs/DEPLOYMENT_RENDER.md`](docs/DEPLOYMENT_RENDER.md) — Render Blueprint (`render.yaml`) backend + PostgreSQL 16 deployment guide
- [`docs/DEPLOYMENT_RAILWAY.md`](docs/DEPLOYMENT_RAILWAY.md) — Railway backend + PostgreSQL `pgvector` deployment guide
- [`docs/DEPLOYMENT_VERCEL.md`](docs/DEPLOYMENT_VERCEL.md) — Vercel frontend + `https://knowledge.tmakerchima.cn` custom domain guide

---

## Known Limitations & Roadmap

- **Live External LLM Evaluation Pending User API Key**: Both local CI and the live Render deployment currently run `AI_PROVIDER=local-test` (`aiConfigured: false`) so visitors can explore the full RAG/Agent platform without paid token billing. Switch `AI_PROVIDER=openai` + `AI_API_KEY` in Render Environment and call `GET /api/v1/admin/evaluation` to benchmark any OpenAI-compatible model (`gpt-4o-mini`, DeepSeek, Qwen, OpenRouter).
- **Render Free Tier Cold Starts**: Free Render web services sleep after 15 minutes of inactivity (~30–60s cold start on first wake). Upgrading to a paid Render/Railway instance eliminates cold starts and database TTL limits.
- **Future Enhancements**: Dedicated cross-encoder API reranker (Cohere/BGE), Redis distributed cache & rate limiting, S3/R2 object storage for uploaded binaries, enterprise SSO (OIDC/SAML), and scheduled incremental knowledge connectors (Confluence/Notion/Feishu).
