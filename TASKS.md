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
- [x] Create `docker-compose.yml` and `railway.json`
- [x] Create `docs/DEPLOYMENT_RAILWAY.md`, `docs/DEPLOYMENT_VERCEL.md`, and `docs/DEMO_GUIDE.md`
- [x] Verifier M0 contract audit & M0 git commit

## M1 — Backend Auth, Multi-Tenant Isolation & RBAC
- [ ] Scaffold `backend/pom.xml`, Flyway migrations, and multi-profile YAML configs
- [ ] Implement JWT authentication (`/api/v1/auth/*`) & workspace user management (`/api/v1/workspace/*`)
- [ ] Implement `/api/health`, unified error handler, and CORS configuration
- [ ] Pass Auth, RBAC, and cross-tenant isolation tests

## M2 — Backend Document Ingestion & Hybrid RAG Pipeline
- [ ] Implement `.pdf` (PDFBox), `.docx` (POI), `.md`, `.txt` parsers + semantic overlapping chunker
- [ ] Implement SHA-256 deduplication, `@Async` ingestion status machine, retry & chunk viewer
- [ ] Implement OpenAI-compatible AI client (timeout/retry/usage) + explicit `local-test` provider
- [ ] Implement auto-detect `PgVectorStore` / `JdbcCosineVectorStore` + Hybrid RRF search + reranker + retrieval logs
- [ ] Implement grounded citation synthesis & anti-hallucination refusal
- [ ] Pass parser, Hybrid RAG, RBAC retrieval, and MockWebServer tests

## M3 — Backend Production Agent Engine, Approvals & Streaming
- [ ] Implement strict 10-state `AgentStateMachine` + `agent_step_traces` logging
- [ ] Implement Tool Registry + JSON Schema `ToolArgumentValidator` (`rag_search`, `document_catalog`, `reimbursement_calculator`, `publish_policy_notice`)
- [ ] Implement Human Approval Gate (`/api/v1/agent/approvals/*`), Idempotency Guard, Interrupt & Resume
- [ ] Implement Multi-turn Conversations & SSE Streaming (`/api/v1/chat/stream`)
- [ ] Implement Admin endpoints, `DemoWorkspaceSeeder`, `RagEvaluationService`, and `backend/Dockerfile`
- [ ] Pass complete `mvn test` suite including 18-case RAG evaluation report

## M4 — Frontend Vue 3 SaaS Application
- [x] Scaffold Vue 3 + TypeScript + Vite + Tailwind CSS + Pinia + Vue Router
- [x] Implement Landing, Auth, App Shell (Light/Dark theme), and Dashboard pages
- [x] Implement AI Chat page (SSE streaming, agent states, inline citations, interrupt/resume, approval card, citation & trace drawer)
- [x] Implement Knowledge Base, Document Management, History & Logs, and Settings pages
- [x] Create `frontend/vercel.json`, `frontend/.env.example`, and Vitest suite
- [x] Pass `type-check`, `npm run build`, and `npm test` (20/20 Vitest + SPA session-reset security fix verified)

## M5 — Live E2E Verification, Honest Evaluation Report & Release Docs
- [ ] Run Verifier independent audit of backend `mvn test` & frontend `npm test` / `npm run build`
- [ ] Execute live full-stack E2E tests (auth, upload, streaming RAG, refusal, RBAC, cross-tenant, approval, interrupt/resume)
- [ ] Write final `README.md` with verified real test & evaluation metrics
- [ ] Final repository audit (zero secrets, clean `git status`) and release commit
