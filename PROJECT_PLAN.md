# Enterprise Knowledge Agent — Project Execution Plan

> Goal: Build an end-to-end, production-ready **Enterprise Knowledge Base & AI Agent SaaS Platform** engineered with strict multi-tenant isolation, RBAC document permissions, Hybrid RAG with source citations & anti-hallucination refusal, and a stateful, observable, interruptible, human-in-the-loop Agent engine.

---

## Milestone Breakdown (6 Independently Testable Milestones)

| Milestone | Scope | Status | Verification Summary |
| :--- | :--- | :---: | :--- |
| **M0** | Architecture, Demo Corpus (5 policies), Eval Dataset (18 cases), Deploy Templates | **DONE** | Committed (`ccb6e38`, `780ab36`); Verifier audited contract & zero secrets |
| **M1** | Multi-Tenant Auth, RBAC & Workspace Backend | **DONE** | Committed (`1bb8178`); `AuthAndTenantIsolationTest` passing |
| **M2** | Document Ingestion Pipeline & Hybrid RAG Retrieval | **DONE** | Committed (`1bb8178`); PDF/DOCX/MD/TXT parsers, Hybrid RRF, OpenAI client mock tests passing |
| **M3** | Production 10-State Agent Engine, Tools, Human Approval, Interrupt/Resume & SSE | **DONE** | Committed (`1bb8178`); 14/14 Maven tests + 18/18 RAG eval (`local-test`) passing; 2 backend security fixes verified |
| **M4** | Enterprise SaaS Frontend (Vue 3 + TypeScript + Tailwind CSS, 8 Views) | **DONE** | Committed (`83bca7f`); 20/20 Vitest, `vue-tsc` 0 errors, `vite build` clean; SPA logout store-reset fix verified |
| **M5** | Live Full-Stack E2E, Honest Evaluation Report & Release Readiness | **DONE** | 14/14 live HTTP E2E + 8-view Chrome audit (0 errors); `docs/EVALUATION_REPORT.md` & `README.md` published |

> **Environment Disclosures**: Automated RAG evaluation ran under `AI_PROVIDER=local-test` (`aiConfigured: false`) with `JdbcCosineVectorStore` (no external LLM API key, no local `pgvector` extension, no local Docker CLI, and no live Railway/Vercel/DNS mutations executed). See [`docs/EVALUATION_REPORT.md`](docs/EVALUATION_REPORT.md) for full details.

### M0 — Architecture, Project Plan, Demo Corpus & Evaluation Dataset
- **Owner**: Architect
- **Scope**:
  - Initialize Git repository (`main` branch) and `.gitignore`.
  - Publish canonical `ARCHITECTURE.md` (Mermaid diagrams + exact REST/SSE contract + database schema + Agent engineering matrix).
  - Publish `PROJECT_PLAN.md`, `TASKS.md`, `.env.example`, `docker-compose.yml`, `railway.json`, and deployment guides (`docs/DEPLOYMENT_RAILWAY.md`, `docs/DEPLOYMENT_VERCEL.md`, `docs/DEMO_GUIDE.md`).
  - Author 5 realistic Chinese enterprise policy documents for fictional company **星辰智联科技有限公司 (StarLink Tech Co., Ltd.)** in `demo-docs/` covering `ALL_EMPLOYEES`, `FINANCE`, and `ADMIN_ONLY` access tiers.
  - Author 18 structured test cases in `eval/eval-dataset.json` covering grounded accuracy, citation verification, unanswerable refusal, RBAC boundaries, and cross-tenant isolation.
- **Verification Gate**: All files present, zero hardcoded secrets, consistent DTO contract audited by Verifier.

---

### M1 — Multi-Tenant Auth, RBAC & Workspace Foundation (Backend)
- **Owner**: Backend
- **Scope**:
  - Spring Boot 3 (Java 21) Maven project (`backend/pom.xml`), Flyway migrations (12 tables), PostgreSQL + pgvector auto-detect / JDBC cosine fallback (`app.vector-store.mode=auto|pgvector|jdbc`), `application.yml` / `application-local.yml` / `application-test.yml`.
  - Stateless JWT security, `POST /api/v1/auth/register`, `/login`, `/me`, `/demo-status`.
  - Workspace & User RBAC management (`ADMIN`/`MEMBER`, 6 departments, strict `workspaceId` scoping).
  - Public `GET /api/health` endpoint reporting DB, vector store mode, AI provider, and configuration status.
  - Global exception handler producing unified error envelopes + configurable CORS.
- **Verification Gate**: Automated JWT, RBAC, and cross-tenant isolation tests pass via `mvn test`.

---

### M2 — Document Ingestion Pipeline & Hybrid RAG Retrieval (Backend)
- **Owner**: Backend
- **Scope**:
  - Multipart document upload (`POST /api/v1/documents/upload`) supporting `.pdf` (Apache PDFBox with page numbers), `.docx` (Apache POI), `.md`, `.txt`.
  - Per-workspace SHA-256 deduplication, async ingestion state machine (`PENDING -> PARSING -> CHUNKING -> EMBEDDING -> READY | FAILED`), retry endpoint, and permission-checked chunk explorer.
  - Pluggable AI Provider layer: OpenAI-compatible HTTP client (timeout + exponential backoff retry + token/cost logging to `api_usage_logs`) + explicit `local-test` deterministic offline provider (`aiConfigured=false`).
  - Hybrid Retrieval (`HYBRID` / `VECTOR` / `KEYWORD`): vector cosine + TF/BM25 lexical search fused with Reciprocal Rank Fusion (RRF) + pluggable `Reranker` + mandatory `workspaceId` & RBAC pre-filtering + `retrieval_logs` persistence.
  - Grounded citation synthesis (`[1]`, `[2]`) and explicit anti-hallucination refusal (`grounded=false`).
- **Verification Gate**: Parser tests (PDF/DOCX/MD/TXT), deduplication, retry, Hybrid RAG, RBAC chunk boundary, and OpenAI client WireMock/MockWebServer tests pass.

---

### M3 — Production Agent Workflow Engine, Tools, Approvals & Streaming (Backend)
- **Owner**: Backend
- **Scope**:
  - Explicit 10-state `AgentStateMachine` (`CREATED` -> `PLANNING` -> `TOOL_VALIDATION` -> `RETRIEVING` -> `TOOL_EXECUTING` -> `AWAITING_APPROVAL` -> `SYNTHESIZING` -> `COMPLETED` / `INTERRUPTED` / `FAILED`) with strict transition guard.
  - Tool Registry + pre-execution JSON Schema `ToolArgumentValidator`: `rag_search`, `document_catalog`, `reimbursement_calculator`, and sensitive `publish_policy_notice`.
  - Human-in-the-loop ADMIN approval workflow (`/api/v1/agent/approvals/*`), idempotency guard (`Idempotency-Key`), cooperative interrupt (`/interrupt`), and checkpoint resume (`/resume`).
  - Multi-turn conversations (`/api/v1/conversations/*`), synchronous `/api/v1/chat/ask`, and real SSE streaming `/api/v1/chat/stream`.
  - Opt-in `DemoWorkspaceSeeder`, Admin observability endpoints (`/api/v1/admin/*`), `RagEvaluationService`, and multi-stage `backend/Dockerfile`.
- **Verification Gate**: Full `mvn test` suite passes including state machine valid/invalid transition tests, schema validation failure tests, retry/timeout, idempotency, interrupt/resume, approval approve/reject, SSE stream, and real 18-case RAG evaluation suite.

---

### M4 — Enterprise SaaS Frontend (Vue 3 + TypeScript + Tailwind CSS)
- **Owner**: Frontend
- **Scope**:
  - Vite + Vue 3 + TypeScript + Pinia + Vue Router + Tailwind CSS with Light/Dark theme persistence.
  - 8 full production views connected to real backend APIs: Landing (`/`), Auth (`/auth`), Dashboard (`/dashboard`), AI Chat (`/chat`, `/chat/:id`) with live SSE streaming, agent state pills, clickable `[1]` citation chips, ungrounded banner, interrupt/resume, interactive ADMIN approval card, and dual-tab Citation + Agent Trace panel; Knowledge Base (`/knowledge`), Document Management (`/documents`), History & Logs (`/history`), and Settings (`/settings`).
  - `frontend/vercel.json`, `frontend/.env.example`, and Vitest unit/component test suite.
- **Verification Gate**: `npm run type-check`, `npm run build`, and `npm test` pass with zero errors; 100% API DTO alignment verified.

---

### M5 — Live Full-Stack E2E Verification, Real Evaluation Report & Release Readiness
- **Owner**: Verifier + Architect
- **Scope**:
  - Boot live backend (`local` profile with demo seed enabled + `local-test` provider) and live Vite frontend server.
  - Execute live E2E journeys: health, workspace registration/login, document upload + ingestion, SSE streaming Q&A with citations, unanswerable refusal, RBAC MEMBER vs FINANCE vs ADMIN boundary checks, cross-tenant zero-leak verification, sensitive tool approval gate, and interrupt/resume.
  - Publish honest, measured RAG Evaluation results and final comprehensive `README.md` with verified commands, test metrics, and Railway + Vercel deployment instructions.
  - Ensure clean git history with milestone commits and zero secrets committed.
- **Verification Gate**: Verifier signs off on live E2E + test counts + zero secrets; final milestone commit pushed cleanly to local `main`.
