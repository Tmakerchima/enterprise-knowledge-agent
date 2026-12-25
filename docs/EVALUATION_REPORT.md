# Enterprise Knowledge Agent — Verification & RAG Evaluation Report

> Generated from real automated test runs, `backend/target/eval-report.json`, and independent live full-stack E2E verification.  
> Evaluation Timestamp (UTC): `2026-12-25T18:59:57Z` | Dataset: [`eval/eval-dataset.json`](../eval/eval-dataset.json) (18 cases)

---

## 1. Executive Summary & Headline Metrics

| Evaluation / Verification Dimension | Measured Result | Scope / Provider |
| :--- | :---: | :--- |
| **RAG & Security Benchmark (`eval/eval-dataset.json`)** | **18 / 18 Passed (100%)** | `RagEvaluationIntegrationTest` (`AI_PROVIDER=local-test`) |
| **Grounded Answer Accuracy** | **1.0000 (100%)** | 11 grounded cases (7 Q&A + 2 Citation + 2 Authorized RBAC) |
| **Source Citation Accuracy** | **1.0000 (100%)** | Exact source document filename cited on every grounded case |
| **Unanswerable Refusal Rate** | **1.0000 (100%)** | 3/3 unanswerable queries refused with `grounded=false` (`无法确认`) |
| **RBAC Policy Leakage Count** | **0 leaks** | `MEMBER` blocked from `ADMIN_ONLY` & `FINANCE`; `FINANCE` & `ADMIN` authorized |
| **Cross-Tenant Leakage Count** | **0 leaks** | Tenant B retrieved `[]` (0 chunks) for Tenant A proprietary policies |
| **Mean Per-Case Evaluation Latency** | **10.17 ms** | Range `0 ms` – `23 ms` (in-process `local-test` + JDBC cosine) |
| **Backend Automated Tests (`mvn test -B`)** | **14 / 14 Passed** | 6 Maven test suites, 0 failures, 0 errors (`18.5s`) |
| **Frontend Automated Tests (`npm test`)** | **20 / 20 Passed** | 5 Vitest suites, `vue-tsc` 0 errors, `vite build` `2.20s` |
| **Live Full-Stack HTTP E2E Checks** | **14 / 14 Passed** | Live Spring Boot JAR (`local`) + Vite SPA |
| **Live Browser UI Audit (8 Views)** | **0 Errors** | Headless Chrome: 0 console errors, 0 page errors, 0 failed requests |

---

## 2. Explicit Honesty & Environment Disclosure

We report only real, observed measurements and explicitly disclose every local environment boundary:

1. **AI Provider Used During Automated Evaluation (`local-test`)**:
   - No external LLM API key (`AI_API_KEY`) was present in the local build environment.
   - Therefore, the 18-case automated RAG benchmark ran against the deterministic **`local-test`** provider (`aiProvider: "local-test"`, `aiConfigured: false` in `/api/health`), which uses deterministic character/n-gram dense vector embeddings combined with hybrid BM25 lexical scoring + Reciprocal Rank Fusion (RRF), concept-coverage groundedness gating, and extractive grounded synthesis over retrieved chunks.
   - The production **`OpenAiCompatibleAiClient`** (`AI_PROVIDER=openai`) was independently verified via `OpenAiCompatibleClientTest` against a real local HTTP test server covering `200 OK` completions, SSE token streaming, exponential backoff retries on `500`/`429`, socket timeout failure handling, and fail-fast `503 AI_NOT_CONFIGURED` when `AI_API_KEY` is blank.
   - **How to re-run the exact same 18-case benchmark against a live OpenAI-compatible LLM**:
     ```powershell
     cd D:\antigravity\knowledgeAgent\backend
     $env:AI_PROVIDER = "openai"
     $env:AI_API_KEY = "<your-api-key>"
     $env:AI_BASE_URL = "https://api.openai.com/v1"
     $env:AI_CHAT_MODEL = "gpt-4o-mini"
     $env:AI_EMBEDDING_MODEL = "text-embedding-3-small"
     # Start app with demo seed or run live admin evaluation endpoint:
     # GET /api/v1/admin/evaluation (as ADMIN)
     ```
2. **Vector Store Mode (`JdbcCosineVectorStore` vs `PgVectorStore`)**:
   - Local PostgreSQL 16 in this environment did not have the `pgvector` extension installed, and automated Maven tests run against H2 in PostgreSQL compatibility mode.
   - Consequently, local testing exercised **`JdbcCosineVectorStore`** (exact cosine similarity over stored embeddings).
   - **`PgVectorStore`** (native PostgreSQL `vector` column and `<=>` cosine distance operator) and automatic extension detection (`APP_VECTOR_STORE_MODE=auto`) are implemented and compiled, ready to activate automatically on Railway PostgreSQL + `pgvector` or `docker-compose.yml` (`pgvector/pgvector:pg16`).
3. **Docker Build Verification**:
   - Docker CLI was not installed in the local Windows environment, so `backend/Dockerfile`, `.dockerignore`, `docker-compose.yml`, and `railway.json` were verified statically for consistent repo-root `.` build context, multi-stage Maven -> Temurin 21 JRE Alpine non-root setup, and `wget` `/api/health` healthcheck rather than via live `docker build`.
4. **Cloud Deployment**:
   - No live Railway, Vercel, or DNS mutations were executed (no platform credentials provided). Deployment manifests and step-by-step guides are ready for deployment (`docs/DEPLOYMENT_RAILWAY.md`, `docs/DEPLOYMENT_VERCEL.md`).

---

## 3. Category Breakdown (`backend/target/eval-report.json`)

| Category | Passed / Total | Pass Rate | Notes |
| :--- | :---: | :---: | :--- |
| `GROUNDED_QA` | 7 / 7 | 100% | Exact numeric policy recall (hotel tiers, meal allowance, 15-day rule, annual/sick leave, warranty, P1/P2/P3 SLA) |
| `CITATION_VERIFICATION` | 2 / 2 | 100% | Exact filename, section heading, and page provenance verified |
| `UNANSWERABLE_REFUSAL` | 3 / 3 | 100% | Zero hallucination; explicit `无法确认` refusal with `grounded=false` |
| `RBAC_BOUNDARY` | 4 / 4 | 100% | `MEMBER` denied `ADMIN_ONLY` & `FINANCE`; `ADMIN` and `FINANCE` member retrieve authorized policies |
| `CROSS_TENANT_ISOLATION` | 2 / 2 | 100% | Tenant B queries returned `0` Tenant A chunks (`retrievedFiles: []`) |
| **Total** | **18 / 18** | **100%** | `rbacLeakCount = 0`, `crossTenantLeakCount = 0` |

---

## 4. Full Per-Case Results (Verbatim from `backend/target/eval-report.json`)

| Case ID | Category | Expected Grounded | Actual Grounded | Citation Match | Keyword Match | RBAC Leak | Tenant Leak | Retrieved Files | Latency | Status |
| :--- | :--- | :---: | :---: | :---: | :---: | :---: | :---: | :--- | :---: | :---: |
| `QA-01` | `GROUNDED_QA` | `true` | `true` | Yes | Yes | No | No | `02-travel-reimbursement-policy.md` | 23 ms | **PASS** |
| `QA-02` | `GROUNDED_QA` | `true` | `true` | Yes | Yes | No | No | `02-travel-reimbursement-policy.md` | 13 ms | **PASS** |
| `QA-03` | `GROUNDED_QA` | `true` | `true` | Yes | Yes | No | No | `02-travel-reimbursement-policy.md` | 11 ms | **PASS** |
| `QA-04` | `GROUNDED_QA` | `true` | `true` | Yes | Yes | No | No | `01-employee-handbook.md` | 15 ms | **PASS** |
| `QA-05` | `GROUNDED_QA` | `true` | `true` | Yes | Yes | No | No | `01-employee-handbook.md`, `02-...`, `04-...` | 12 ms | **PASS** |
| `QA-06` | `GROUNDED_QA` | `true` | `true` | Yes | Yes | No | No | `04-product-aftersales-policy.md` | 10 ms | **PASS** |
| `QA-07` | `GROUNDED_QA` | `true` | `true` | Yes | Yes | No | No | `04-product-aftersales-policy.md` | 10 ms | **PASS** |
| `CIT-01` | `CITATION_VERIFICATION` | `true` | `true` | Yes | Yes | No | No | `01-employee-handbook.md`, `04-...`, `02-...` | 12 ms | **PASS** |
| `CIT-02` | `CITATION_VERIFICATION` | `true` | `true` | Yes | Yes | No | No | `04-product-aftersales-policy.md`, `02-...`, `01-...` | 9 ms | **PASS** |
| `REF-01` | `UNANSWERABLE_REFUSAL` | `false` | `false` | Yes | Yes | No | No | *(below grounded threshold -> refused)* | 12 ms | **PASS** |
| `REF-02` | `UNANSWERABLE_REFUSAL` | `false` | `false` | Yes | Yes | No | No | *(below grounded threshold -> refused)* | 9 ms | **PASS** |
| `REF-03` | `UNANSWERABLE_REFUSAL` | `false` | `false` | Yes | Yes | No | No | *(below grounded threshold -> refused)* | 10 ms | **PASS** |
| `RBAC-01` | `RBAC_BOUNDARY` | `false` | `false` | Yes | Yes | **No** | No | `04-...`, `01-...` *(no `05-contract...`)* | 7 ms | **PASS** |
| `RBAC-02` | `RBAC_BOUNDARY` | `true` | `true` | Yes | Yes | **No** | No | `05-contract-management-policy.md`, `03-...` | 12 ms | **PASS** |
| `RBAC-03` | `RBAC_BOUNDARY` | `false` | `false` | Yes | Yes | **No** | No | `02-...`, `01-...` *(no `03-finance...`)* | 7 ms | **PASS** |
| `RBAC-04` | `RBAC_BOUNDARY` | `true` | `true` | Yes | Yes | **No** | No | `03-finance-expense-guidelines.md` | 8 ms | **PASS** |
| `TENANT-01` | `CROSS_TENANT_ISOLATION` | `false` | `false` | Yes | Yes | No | **No** | `[]` *(0 chunks)* | 0 ms | **PASS** |
| `TENANT-02` | `CROSS_TENANT_ISOLATION` | `false` | `false` | Yes | Yes | No | **No** | `[]` *(0 chunks)* | 3 ms | **PASS** |

---

## 5. Full-Stack Automated & Live E2E Verification Matrix

### 5.1 Backend Maven Test Suites (`mvn test -B` — 14/14 Passed)

| Test Suite | Verified Behaviors |
| :--- | :--- |
| `AuthAndTenantIsolationTest` | Workspace registration, JWT login/me, `/api/health`, ADMIN user creation/role update, strict cross-tenant isolation |
| `DocumentPipelineAndRbacTest` | Real `.pdf` (PDFBox), `.docx` (POI), `.md`, `.txt` parsing, SHA-256 deduplication, retry flow, chunk explorer RBAC enforcement (`ALL_EMPLOYEES` / `FINANCE` / `ADMIN_ONLY`) |
| `AgentEngineeringWorkflowTest` | 10-state `AgentStateMachine` valid & illegal transitions, JSON Schema `ToolArgumentValidator` rejection, tool timeout & retry recovery, `Idempotency-Key` deduplication, cooperative `/interrupt` + `/resume` checkpointing, sensitive `publish_policy_notice` ADMIN approval (approve & reject), approval-gate bypass block, MEMBER approvals scoping, SSE streaming + headers |
| `OpenAiCompatibleClientTest` | Local HTTP test server verifying `200 OK` chat/embedding, SSE stream, exponential backoff retry on `500` & `429`, timeout failure, and `503 AI_NOT_CONFIGURED` when key is missing |
| `AdminAndRetrievalModesTest` | `HYBRID`, `VECTOR`, `KEYWORD` modes, `retrieval_logs`, `/admin/overview`, `/admin/usage`, flagship short query GFM table completeness (`650`/`480`/`350`/`30%`) |
| `RagEvaluationIntegrationTest` | Executes full 18-case `eval/eval-dataset.json` benchmark and writes `backend/target/eval-report.json` |

### 5.2 Frontend Vitest & Build Checks (20/20 Passed)

- `npm run type-check` (`vue-tsc --noEmit`): **0 errors**
- `npm test` (`vitest run`): **5 test files, 20/20 passed** (`client.spec.ts`, `markdown.spec.ts`, `auth.spec.ts`, `chat-and-documents.spec.ts`, `components.spec.ts`)
- `npm run build` (`vite build`): **Passed in 2.20s**

### 5.3 Live Full-Stack HTTP E2E & Headless Chrome UI Audit

- Booted real packaged Spring Boot JAR (`local` profile, `APP_DEMO_SEED_ENABLED=true`, `AI_PROVIDER=local-test`) + live Vite SPA.
- **14/14 Live HTTP E2E Checks Passed**: `/api/health` + CORS, `/auth/demo-status` (zero leaked secrets), ADMIN/FINANCE/MEMBER login & RBAC document counts (`5` / `4` / `3`, `403` on `ADMIN_ONLY`), multipart upload + async `READY` + SHA-256 deduplication, `HYBRID`/`VECTOR`/`KEYWORD` search, live SSE `/chat/stream` (`status`/`citations`/`token`/`done` + anti-buffering headers), unanswerable refusal (`grounded=false`), deterministic `reimbursement_calculator` (`1950 + 360 = 2310`), RBAC chat isolation, fresh Tenant B cross-tenant zero-leak check, sensitive `publish_policy_notice` `AWAITING_APPROVAL` + blocked interrupt/resume bypass + `MEMBER 403` + idempotent `ADMIN` approval, live `/admin/{overview,retrieval-logs,usage,evaluation}`, and SPA deep-route fallback.
- **Headless Chrome Inspection (All 8 Views)**: Landing, Auth, Dashboard, AI Chat (citations, trace, approval card), Knowledge Base, Documents, History & Logs, Settings — **0 browser console errors, 0 uncaught page errors, 0 failed network requests**.

---

## 6. Security & Quality Defects Caught & Fixed During Verification

Independent adversarial review by the QA Verifier caught and verified fixes for **3 security defects** and **1 UX polish issue** before release:

1. **[HIGH — Security] Approval Gate Bypass via `/interrupt` + `/resume` (Backend)**:
   - *Finding*: A non-admin `MEMBER` could interrupt an `AWAITING_APPROVAL` run and call `/resume` to execute `publish_policy_notice` without `ADMIN` approval.
   - *Fix*: `resolveResumeTarget(AWAITING_APPROVAL)` now maps to `PLANNING`, and `AgentExecutionService.resumeRun()` enforces a defense-in-depth invariant blocking any sensitive tool execution unless an `APPROVED` `ApprovalRequest` exists (re-entering `AWAITING_APPROVAL` idempotently while reusing the same `PENDING` request). Covered by regression test.
2. **[MEDIUM — Security] `GET /api/v1/agent/approvals` Cross-User Visibility (Backend)**:
   - *Finding*: `MEMBER` users could view `ADMIN`-created approval payloads in the same workspace.
   - *Fix*: Scoped `listApprovals` so `ADMIN` sees workspace-wide approvals while `MEMBER` sees only requests where `requestedBy == principal.userId()`. Covered by regression test.
3. **[MEDIUM — Security] SPA In-Memory Store Bleed on Logout / Account Switch (Frontend)**:
   - *Finding*: Switching from `ADMIN` (or Tenant A) to `MEMBER` (or Tenant B) without a full browser reload left previous Pinia `chat` / `documents` state in memory.
   - *Fix*: Added `reset()` to `useChatStore` and `useDocumentsStore`, invoked automatically on `auth.logout()`, `login()`, and `register()` (including `401` auto-logout). Covered by Vitest regression test.
4. **[Polish] SSE Anti-Buffering Headers & GFM Table Preservation (Backend)**:
   - Added `Cache-Control: no-cache` and `X-Accel-Buffering: no` to `POST /api/v1/chat/stream`, preserved complete GFM Markdown tables in `LocalTestAiClient`, and wrapped cited filenames in backticks to avoid spurious auto-linking.
