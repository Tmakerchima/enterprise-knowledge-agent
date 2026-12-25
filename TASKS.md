# Enterprise Knowledge Agent — Master Task Tracker

> Maintained by Architect & updated at each milestone verification gate.

## M0 — Architecture, Demo Corpus & Deploy Templates
- [x] Initialize Git repository (`main` branch) and `.gitignore`
- [x] Create `PROJECT_PLAN.md` (6-milestone roadmap)
- [x] Create `ARCHITECTURE.md` (Mermaid diagrams + canonical REST/SSE API contract + Agent compliance matrix)
- [x] Create `TASKS.md` (this tracker)
- [x] Create `.env.example` (placeholder secrets only)
- [x] Create 5 fictional Chinese enterprise policy documents in `demo-docs/` (`ALL_EMPLOYEES`, `FINANCE`, `ADMIN_ONLY`)
- [x] Create 18-case RAG & security evaluation dataset in `eval/eval-dataset.json`
- [x] Create `docker-compose.yml`, `.dockerignore`, and `railway.json` (unified repo-root `.` Docker build context)
- [x] Create `docs/DEPLOYMENT_RAILWAY.md`, `docs/DEPLOYMENT_VERCEL.md`, and `docs/DEMO_GUIDE.md`
- [x] Verifier M0 contract audit & M0 git commits (`ccb6e38`, `780ab36`)

## M1 — Backend Auth, Multi-Tenant Isolation & RBAC
- [x] Scaffold `backend/pom.xml`, Flyway `V1__init_schema.sql` (12 tables), and multi-profile YAML configs
- [x] Implement stateless JWT authentication (`/api/v1/auth/*`) & workspace user management (`/api/v1/workspace/*`)
- [x] Implement `/api/health`, unified error handler, Railway `DATABASE_URL` auto-converter, and CORS configuration
- [x] Pass Auth, RBAC, and cross-tenant isolation tests (`AuthAndTenantIsolationTest`)

## M2 — Backend Document Ingestion & Hybrid RAG Pipeline
- [x] Implement `.pdf` (PDFBox 3.0.4), `.docx` (POI 5.4.1), `.md`, `.txt` parsers + semantic overlapping chunker
- [x] Implement SHA-256 deduplication, `Idempotency-Key`, `@Async` ingestion state machine, retry & RBAC chunk viewer
- [x] Implement OpenAI-compatible AI client (timeout/backoff retry/usage cost/503 fail-fast) + explicit `local-test` provider
- [x] Implement auto-detect `PgVectorStore` / `JdbcCosineVectorStore` + Hybrid RRF search + `LexicalBoostReranker` + `retrieval_logs`
- [x] Implement grounded citation synthesis & anti-hallucination refusal (`grounded=false`)
- [x] Pass parser, Hybrid RAG, RBAC retrieval, and local HTTP mock OpenAI client tests (`DocumentPipelineAndRbacTest`, `OpenAiCompatibleClientTest`, `AdminAndRetrievalModesTest`)

## M3 — Backend Production Agent Engine, Approvals & Streaming
- [x] Implement strict 10-state `AgentStateMachine` + `agent_step_traces` logging
- [x] Implement Tool Registry + JSON Schema `ToolArgumentValidator` (`rag_search`, `document_catalog`, `reimbursement_calculator`, sensitive `publish_policy_notice`)
- [x] Implement Human Approval Gate (`/api/v1/agent/approvals/*`), Idempotency Guard, Interrupt & Checkpoint Resume (including verified bypass-prevention & MEMBER approvals scoping fixes)
- [x] Implement Multi-turn Conversations & SSE Streaming (`/api/v1/chat/stream` with anti-buffering headers)
- [x] Implement Admin endpoints, opt-in `DemoWorkspaceSeeder`, `RagEvaluationService`, and repo-root-aligned `backend/Dockerfile`
- [x] Pass complete `mvn test -B` suite (**14/14 passed**, 6 suites) + 18/18 RAG evaluation (`local-test`) & commit M1–M3 (`1bb8178`)

## M4 — Frontend Vue 3 SaaS Application
- [x] Scaffold Vue 3 + TypeScript + Vite + Tailwind CSS + Pinia + Vue Router
- [x] Implement Landing, Auth, App Shell (Light/Dark theme), and Dashboard pages
- [x] Implement AI Chat page (SSE streaming, agent states, inline citations, interrupt/resume, approval card, citation & trace drawer)
- [x] Implement Knowledge Base, Document Management, History & Logs, and Settings pages
- [x] Create `frontend/vercel.json`, `frontend/.env.example`, and Vitest suite
- [x] Pass `type-check` (0 errors), `npm run build` (`2.20s`), and `npm test` (**20/20 Vitest** + SPA session-reset security fix verified) & commit M4 (`83bca7f`)

## M5 — Live E2E Verification, Honest Evaluation Report & Release Docs
- [x] Verifier independent audit of backend (`14/14` Maven, `18/18` eval) & frontend (`20/20` Vitest, `vue-tsc`, `vite build`)
- [x] Live full-stack E2E tests (**14/14 HTTP E2E** + **8-view headless Chrome UI audit** with 0 console/page/network errors)
- [x] Write honest [`docs/EVALUATION_REPORT.md`](docs/EVALUATION_REPORT.md) with verbatim `eval-report.json` metrics & explicit environment disclosures
- [x] Write GitHub-showcase [`README.md`](README.md) with architecture, setup, env vars, DB init, deploy guides, real metrics & roadmap
- [x] Final repository audit (zero secrets, zero tracked build artifacts, clean `git status`) and M5 release commit

## Post-Release / Requires User Credentials (Out of Local Scope)
- [ ] Run live external LLM benchmark (`AI_PROVIDER=openai` with real `AI_API_KEY`) via `GET /api/v1/admin/evaluation`
- [ ] Run `docker compose up --build` on a host with Docker installed to verify container build live
- [ ] Deploy backend to Railway (with `pgvector`) and frontend to Vercel (`https://knowledge.tmakerchima.cn` + manual DNS CNAME)
