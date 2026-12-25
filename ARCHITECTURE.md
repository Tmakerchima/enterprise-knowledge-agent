# Enterprise Knowledge Agent — System Architecture & Canonical API Contract

> Version: 1.0 | Project: Enterprise Knowledge Agent (企业级知识库智能问答与 Agent 平台)  
> Repository Root: `D:\antigravity\knowledgeAgent`

---

## 1. Architecture Overview

Enterprise Knowledge Agent is a multi-tenant, RBAC-enforced Enterprise RAG & Production Agent SaaS platform built with **Spring Boot 3 (Java 21)**, **PostgreSQL + pgvector (with automatic JDBC cosine fallback)**, and **Vue 3 + TypeScript + Tailwind CSS**.

### 1.1 System Architecture Diagram

```mermaid
flowchart TB
    subgraph Client["Frontend SPA (Vue 3 + TypeScript + Tailwind CSS)"]
        UI["8 Enterprise SaaS Views\nLanding · Auth · Dashboard · AI Chat\nKnowledge · Documents · History · Settings"]
        SSEClient["Fetch SSE Stream Client\n(status / citations / token / approval / done)"]
    end

    subgraph Edge["Gateway / Security Layer (Spring Security)"]
        CORS["CORS Policy\n(CORS_ALLOWED_ORIGINS)"]
        JWT["Stateless JWT Filter\n(Tenant WorkspaceId + Role + Dept)"]
        IDEMP["Idempotency Key Guard\n(idempotency_records)"]
    end

    subgraph Core["Backend Core Services (Spring Boot 3 / Java 21)"]
        AuthSvc["Auth & Workspace Service\n(RBAC + Multi-Tenant)"]
        DocSvc["Document Ingestion Pipeline\n(@Async: Parse -> Chunk -> Embed)"]
        RagSvc["Hybrid RAG Retrieval Engine\n(Vector + Keyword BM25 + RRF + Rerank)"]
        AgentEngine["Production Agent Workflow Engine\n(Explicit State Machine + Checkpoint)"]
        ToolReg["Tool Registry & JSON Schema Validator\n(rag_search · document_catalog\nreimbursement_calculator · publish_policy_notice)"]
        ApprovalSvc["Human-in-the-Loop Approval Gate\n(ADMIN Approve / Reject)"]
        EvalSvc["RAG Evaluation & Audit Service"]
    end

    subgraph AI["Pluggable AI Provider Abstraction"]
        OpenAI["OpenAI-Compatible HTTP Client\n(Timeout + Exponential Backoff Retry\n+ Token & Cost Accounting)"]
        LocalTest["Explicit local-test Provider\n(Offline / CI Deterministic Mode\naiConfigured=false)"]
    end

    subgraph Data["Persistence Layer (PostgreSQL 16)"]
        RelDB[("Relational Tables\nworkspaces · users · documents\nconversations · messages · retrieval_logs\nagent_runs · agent_step_traces\napproval_requests · api_usage_logs")]
        VecDB[("Vector Store (Auto-Detect)\nPgVectorStore (pgvector <=>)\nOR JdbcCosineVectorStore (fallback)")]
        FileStore[("Document Blob Storage\n(SHA-256 Deduplicated)")]
    end

    UI --> CORS
    SSEClient --> CORS
    CORS --> JWT --> IDEMP
    IDEMP --> AuthSvc & DocSvc & RagSvc & AgentEngine & ApprovalSvc & EvalSvc
    DocSvc --> FileStore & VecDB & AI
    RagSvc --> VecDB & RelDB
    AgentEngine --> ToolReg & RagSvc & ApprovalSvc & AI & RelDB
    ToolReg --> RagSvc & ApprovalSvc
    AI --> OpenAI & LocalTest
```

---

## 2. Document Ingestion & Hybrid RAG Pipeline

```mermaid
flowchart LR
    Upload["POST /documents/upload\n(PDF / DOCX / TXT / MD)"] --> Hash["SHA-256 Deduplication\n(per workspaceId)"]
    Hash -->|New Content| Pending["Status: PENDING\nPersist Document Metadata"]
    Hash -->|Duplicate| Dedup["Return Existing Doc\n(deduplicated=true)"]
    Pending --> Async["@Async Ingestion Worker"]
    Async --> Parse["PARSING\nPDFBox (page#) · POI (headings)\nMarkdown/TXT (sections)"]
    Parse --> Chunk["CHUNKING\nSemantic-Aware Overlap\nPreserve page/section/paragraph"]
    Chunk --> Embed["EMBEDDING\nBatch Embeddings via AI Provider\nStore in pgvector / embedding_json"]
    Embed --> Ready["Status: READY\nSearchable under RBAC"]
    Parse & Chunk & Embed -.->|Exception| Failed["Status: FAILED\nerrorMessage + /retry"]

    subgraph QueryTime["Query-Time Hybrid Retrieval"]
        Q["User Query + JWT Context\n(workspaceId, role, department)"] --> Filter["Mandatory Pre-Filter\nworkspace_id = ?\nAND access_level IN allowed"]
        Filter --> Vec["Vector Search\n(Cosine Similarity)"]
        Filter --> Kw["Keyword Search\n(TF / BM25 Lexical Score)"]
        Vec & Kw --> RRF["Reciprocal Rank Fusion\nscore = sum(1 / (k + rank))"]
        RRF --> Rerank["Pluggable Reranker\n(LexicalBoost / API Hook)"]
        Rerank --> Log["Persist retrieval_logs"]
        Log --> Ground{"Evidence >= Threshold?"}
        Ground -->|Yes| Cite["Assemble Grounded Context\nwith [1], [2] Citations"]
        Ground -->|No| Refuse["Anti-Hallucination Refusal\ngrounded=false\n根据现有企业知识库资料，无法确认该问题"]
    end
```

---

## 3. Production Agent Workflow State Machine

Every chat/agent execution is persisted as an `agent_runs` record driven by a strict `AgentStateMachine`. Any illegal transition throws `IllegalStateTransitionException` (HTTP `409 INVALID_STATE_TRANSITION`). Every step transition, validated tool argument, latency, token count, and error is logged in `agent_step_traces`.

```mermaid
stateDiagram-v2
    [*] --> CREATED
    CREATED --> PLANNING
    CREATED --> FAILED

    PLANNING --> TOOL_VALIDATION: Tool call selected
    PLANNING --> RETRIEVING: Direct RAG query
    PLANNING --> SYNTHESIZING: Direct response / refusal
    PLANNING --> INTERRUPTED: Cooperative interrupt
    PLANNING --> FAILED

    TOOL_VALIDATION --> RETRIEVING: Validated rag_search
    TOOL_VALIDATION --> TOOL_EXECUTING: Validated safe tool
    TOOL_VALIDATION --> AWAITING_APPROVAL: Sensitive action (publish_policy_notice)
    TOOL_VALIDATION --> INTERRUPTED: Cooperative interrupt
    TOOL_VALIDATION --> FAILED: Schema validation failed

    RETRIEVING --> SYNTHESIZING: Evidence assembled
    RETRIEVING --> TOOL_VALIDATION: Follow-up tool needed
    RETRIEVING --> INTERRUPTED: Cooperative interrupt
    RETRIEVING --> FAILED

    TOOL_EXECUTING --> SYNTHESIZING: Tool output returned
    TOOL_EXECUTING --> INTERRUPTED: Cooperative interrupt
    TOOL_EXECUTING --> FAILED: Timeout / retries exhausted

    AWAITING_APPROVAL --> TOOL_EXECUTING: ADMIN Approved (idempotent)
    AWAITING_APPROVAL --> SYNTHESIZING: ADMIN Rejected (report denial)
    AWAITING_APPROVAL --> INTERRUPTED: Cooperative interrupt
    AWAITING_APPROVAL --> FAILED

    SYNTHESIZING --> COMPLETED: Answer persisted + usage logged
    SYNTHESIZING --> INTERRUPTED: Cooperative interrupt
    SYNTHESIZING --> FAILED

    INTERRUPTED --> PLANNING: POST /resume (from checkpoint)
    INTERRUPTED --> RETRIEVING: POST /resume (from checkpoint)
    INTERRUPTED --> TOOL_EXECUTING: POST /resume (from checkpoint)
    INTERRUPTED --> SYNTHESIZING: POST /resume (from checkpoint)
    INTERRUPTED --> FAILED

    COMPLETED --> [*]
    FAILED --> [*]
```

### 3.1 Agent Engineering Compliance Matrix

| Requirement | Concrete Implementation |
| :--- | :--- |
| **Explicit State Machine** | `AgentRunState` enum (10 states) + `AgentStateMachine.transition(run, target)` enforcing whitelist transitions; illegal transitions raise `IllegalStateTransitionException`. |
| **Tool Registry & JSON Schema Validation** | Every tool declares `name`, `description`, `sensitive`, `inputSchema`, `outputSchema`. `ToolArgumentValidator` validates required fields, types, enums, min/max constraints BEFORE `TOOL_EXECUTING`. |
| **Registered Tools** | 1. `rag_search` (safe, RBAC-scoped hybrid retrieval)<br>2. `document_catalog` (safe, lists accessible document metadata)<br>3. `reimbursement_calculator` (safe, deterministic travel hotel + meal budget calculator from policy rules)<br>4. `publish_policy_notice` (**SENSITIVE**, requires ADMIN human approval). |
| **Execution Logs & Traceability** | `agent_step_traces` records `stepOrder`, `fromState`, `toState`, `stepName`, `toolName`, `inputJson`, `outputJson`, `status`, `latencyMs`, `errorMessage`, `createdAt`. |
| **Timeout & Retry** | Configurable per-call timeout (`AI_TIMEOUT_SECONDS`) + bounded exponential backoff retries (`AI_MAX_RETRIES`) on transient 429/5xx/socket timeouts. |
| **Idempotency Keys** | `Idempotency-Key` HTTP header (or `idempotencyKey` body field) backed by `idempotency_records` (scoped by `workspaceId + endpoint + key`) prevents duplicate uploads, duplicate chat runs, and duplicate approval executions. |
| **Cooperative Interrupt & Checkpoint Recovery** | `POST /api/v1/agent/runs/{runId}/interrupt` marks `interruptRequested=true`, persists structured `checkpointJson` (accumulated citations, tool results, resumeTargetState), and transitions to `INTERRUPTED`. `POST /api/v1/agent/runs/{runId}/resume` loads checkpoint and finishes without redoing completed steps. |
| **Human-in-the-Loop Approval Gate** | Sensitive tool (`publish_policy_notice`) never executes directly; run transitions to `AWAITING_APPROVAL` and creates `approval_requests` (`PENDING`). Only an `ADMIN` in the same workspace can call `POST /api/v1/agent/approvals/{id}/decision` (`approved=true|false`). |

---

## 4. Multi-Tenant & RBAC Data Isolation

```mermaid
flowchart TD
    Req["Authenticated Request\nJWT Claims: userId, workspaceId, role, department"] --> TenantGate["Tenant Isolation Filter\nALL SQL / JPA / Vector Queries\nMANDATORY: WHERE workspace_id = :workspaceId"]
    TenantGate --> RBAC["Document Access Level Evaluator"]

    RBAC -->|role == ADMIN| AdminAllow["Allowed Access Levels:\nALL_EMPLOYEES + FINANCE + ADMIN_ONLY"]
    RBAC -->|role == MEMBER & dept == FINANCE| FinAllow["Allowed Access Levels:\nALL_EMPLOYEES + FINANCE"]
    RBAC -->|role == MEMBER & dept != FINANCE| MemAllow["Allowed Access Levels:\nALL_EMPLOYEES ONLY"]

    AdminAllow & FinAllow & MemAllow --> DBQuery["Retrieve Documents / Chunks /\nConversations / Logs"]
    DBQuery --> ZeroLeak["Guarantee:\n1. Cross-tenant chunks = 0\n2. Unauthorized accessLevel chunks = 0"]
```

### 4.1 Roles, Departments & Document Access Levels

- **Roles (`Role`)**: `ADMIN`, `MEMBER`
- **Departments (`Department`)**: `GENERAL`, `FINANCE`, `HR`, `LEGAL`, `SUPPORT`, `ENGINEERING`
- **Document Access Levels (`AccessLevel`)**:
  - `ALL_EMPLOYEES`: readable by all active users in the same workspace.
  - `FINANCE`: readable by `ADMIN` OR users with `department == FINANCE` in the same workspace.
  - `ADMIN_ONLY`: readable ONLY by `ADMIN` in the same workspace.

---

## 5. Deployment Topology

```mermaid
flowchart LR
    User["Enterprise User Browser"] -->|HTTPS| DNS["Custom Domain\nhttps://knowledge.tmakerchima.cn"]
    DNS -->|CNAME / A| Vercel["Vercel Edge Network\nVue 3 SPA (frontend/)\nvercel.json SPA rewrites"]
    Vercel -->|HTTPS API + SSE\nVITE_API_BASE_URL| Railway["Railway Service\nSpring Boot 3 Container\n(backend/Dockerfile)\nHealthcheck: /api/health"]
    Railway -->|Private Network\nDATABASE_URL| PG[("Railway Managed PostgreSQL 16\n+ pgvector Extension")]
    Railway -->|HTTPS Outbound\nAI_BASE_URL + AI_API_KEY| LLM["OpenAI-Compatible LLM\n& Embedding API\n(OpenAI / DeepSeek / Qwen / OpenRouter)"]
```

- **Vector Store Auto-Detection (`APP_VECTOR_STORE_MODE`)**:
  - `auto` (default): probes `pg_extension` for `vector` at startup. On Railway PostgreSQL with pgvector, activates `PgVectorStore` (native `vector` column + cosine distance `<=>`). On local PostgreSQL without pgvector or H2 test DB, cleanly falls back to `JdbcCosineVectorStore` over `embedding_json` with exact cosine similarity calculation.
  - Explicit overrides: `pgvector` (fail-fast if extension unavailable) or `jdbc`.
- **AI Provider Modes (`AI_PROVIDER`)**:
  - `openai` (production default): calls OpenAI-compatible `/chat/completions` and `/embeddings` endpoints. If `AI_API_KEY` is blank, returns structured `503 AI_NOT_CONFIGURED` rather than faking responses.
  - `local-test` (local preview & CI tests only): deterministic n-gram dense embeddings + extractive grounded synthesis over retrieved chunks enforcing real citation & anti-hallucination refusal rules. `/api/health` transparently reports `aiProvider: "local-test"` and `aiConfigured: false`.

---

## 6. Database Schema Overview

Managed via Flyway migrations (`backend/src/main/resources/db/migration/`):

1. `workspaces` — `id`, `name`, `slug`, `plan`, `created_at`
2. `users` — `id`, `workspace_id`, `email`, `password_hash`, `full_name`, `role`, `department`, `active`, `created_at`
3. `documents` — `id`, `workspace_id`, `title`, `file_name`, `file_type`, `file_size_bytes`, `content_hash`, `storage_path`, `category`, `access_level`, `status`, `chunk_count`, `error_message`, `uploaded_by`, `created_at`, `updated_at`
4. `document_chunks` — `id`, `workspace_id`, `document_id`, `chunk_index`, `page_number`, `section_title`, `paragraph_index`, `content`, `token_estimate`, `access_level`, `category`, `embedding_json`, (optional native `embedding_vector vector(n)` when pgvector enabled), `created_at`
5. `conversations` — `id`, `workspace_id`, `user_id`, `title`, `created_at`, `updated_at`
6. `messages` — `id`, `workspace_id`, `conversation_id`, `role` (`USER` | `ASSISTANT` | `SYSTEM`), `content`, `grounded`, `citations_json`, `agent_run_id`, `created_at`
7. `retrieval_logs` — `id`, `workspace_id`, `user_id`, `query`, `mode`, `top_k`, `result_count`, `top_score`, `grounded`, `latency_ms`, `created_at`
8. `agent_runs` — `id`, `workspace_id`, `user_id`, `conversation_id`, `user_message`, `state`, `current_step`, `interrupt_requested`, `checkpoint_json`, `final_answer`, `grounded`, `error_message`, `idempotency_key`, `latency_ms`, `created_at`, `updated_at`
9. `agent_step_traces` — `id`, `run_id`, `workspace_id`, `step_order`, `from_state`, `to_state`, `step_name`, `tool_name`, `input_json`, `output_json`, `status`, `latency_ms`, `error_message`, `created_at`
10. `approval_requests` — `id`, `workspace_id`, `run_id`, `requested_by`, `tool_name`, `action_summary`, `arguments_json`, `status` (`PENDING` | `APPROVED` | `REJECTED`), `reviewed_by`, `review_comment`, `result_json`, `created_at`, `reviewed_at`
11. `api_usage_logs` — `id`, `workspace_id`, `user_id`, `run_id`, `provider`, `model`, `operation`, `prompt_tokens`, `completion_tokens`, `total_tokens`, `estimated_cost_usd`, `latency_ms`, `created_at`
12. `idempotency_records` — `id`, `workspace_id`, `endpoint`, `idempotency_key`, `request_hash`, `status_code`, `response_body`, `created_at`

---

## 7. Canonical REST & SSE API Contract

All JSON payloads use `camelCase`. All timestamps use ISO-8601 UTC (`2026-01-01T00:00:00Z`). All protected endpoints require `Authorization: Bearer <jwt>`.

### 7.1 Standard Error Envelope (All 4xx / 5xx)

```json
{
  "timestamp": "2026-01-01T12:00:00Z",
  "status": 400,
  "error": "Bad Request",
  "code": "VALIDATION_ERROR",
  "message": "Invalid tool arguments for reimbursement_calculator",
  "path": "/api/v1/chat/ask",
  "validationErrors": {
    "nights": "must be between 1 and 60"
  }
}
```

Standard error `code` values: `VALIDATION_ERROR`, `INVALID_CREDENTIALS`, `UNAUTHORIZED`, `FORBIDDEN`, `RESOURCE_NOT_FOUND`, `DUPLICATE_RESOURCE`, `IDEMPOTENCY_CONFLICT`, `INVALID_STATE_TRANSITION`, `TOOL_VALIDATION_ERROR`, `UNSUPPORTED_FILE_TYPE`, `AI_NOT_CONFIGURED`, `AI_PROVIDER_ERROR`, `INTERNAL_ERROR`.

---

### 7.2 Health Endpoint (Public)

#### `GET /api/health`
Response `200 OK`:
```json
{
  "status": "UP",
  "database": "UP",
  "vectorStoreMode": "jdbc",
  "aiProvider": "openai",
  "aiConfigured": true,
  "timestamp": "2026-01-01T12:00:00Z"
}
```

---

### 7.3 Authentication (`/api/v1/auth/*`)

#### `POST /api/v1/auth/register` (Public — creates new Workspace + ADMIN user)
Request:
```json
{
  "workspaceName": "星辰智联科技有限公司",
  "fullName": "张明",
  "email": "admin@company.com",
  "password": "StrongPassword123!"
}
```
Response `201 Created`:
```json
{
  "accessToken": "<jwt>",
  "tokenType": "Bearer",
  "expiresIn": 86400,
  "user": {
    "id": "uuid",
    "workspaceId": "uuid",
    "email": "admin@company.com",
    "fullName": "张明",
    "role": "ADMIN",
    "department": "GENERAL",
    "active": true,
    "createdAt": "2026-01-01T12:00:00Z"
  },
  "workspace": {
    "id": "uuid",
    "name": "星辰智联科技有限公司",
    "slug": "starlink-tech",
    "plan": "ENTERPRISE",
    "createdAt": "2026-01-01T12:00:00Z"
  }
}
```

#### `POST /api/v1/auth/login` (Public)
Request: `{ "email": "admin@company.com", "password": "..." }`  
Response `200 OK`: Same `AuthResponse` shape as `/register`.

#### `GET /api/v1/auth/me` (Authenticated)
Response `200 OK`: `{ "user": UserProfile, "workspace": WorkspaceSummary }`

#### `GET /api/v1/auth/demo-status` (Public)
Response `200 OK`:
```json
{
  "enabled": true,
  "workspaceName": "星辰智联科技有限公司（演示空间）",
  "accounts": [
    {
      "email": "admin@starlinktech.demo",
      "displayName": "演示管理员（全权限）",
      "role": "ADMIN",
      "department": "GENERAL"
    },
    {
      "email": "finance@starlinktech.demo",
      "displayName": "演示财务专员（财务+全员）",
      "role": "MEMBER",
      "department": "FINANCE"
    },
    {
      "email": "member@starlinktech.demo",
      "displayName": "演示普通员工（仅全员）",
      "role": "MEMBER",
      "department": "ENGINEERING"
    }
  ]
}
```

---

### 7.4 Workspace & User Management (`/api/v1/workspace/*`)

- `GET /api/v1/workspace` (Authenticated) -> `{ id, name, slug, plan, memberCount, documentCount, createdAt }`
- `GET /api/v1/workspace/users` (Authenticated) -> `UserProfile[]`
- `POST /api/v1/workspace/users` (`ADMIN` only)
  - Request: `{ "email": "...", "fullName": "...", "password": "...", "role": "MEMBER", "department": "FINANCE" }`
  - Response `201 Created`: `UserProfile`
- `PATCH /api/v1/workspace/users/{id}` (`ADMIN` only)
  - Request: `{ "fullName": "...", "role": "ADMIN", "department": "LEGAL", "active": true }`
  - Response `200 OK`: `UserProfile`

---

### 7.5 Document Management (`/api/v1/documents/*`)

- `POST /api/v1/documents/upload` (Authenticated, `multipart/form-data`, optional `Idempotency-Key` header)
  - Parts: `file` (required: `.pdf`, `.docx`, `.txt`, `.md`), `title` (optional), `accessLevel` (`ALL_EMPLOYEES` | `FINANCE` | `ADMIN_ONLY`), `category` (optional, default `GENERAL`).
  - Response `202 Accepted` (or `200 OK` if deduplicated):
    ```json
    {
      "id": "uuid",
      "workspaceId": "uuid",
      "title": "差旅管理与报销制度",
      "fileName": "02-travel-reimbursement-policy.md",
      "fileType": "MD",
      "fileSizeBytes": 4820,
      "contentHash": "sha256-hex",
      "category": "TRAVEL",
      "accessLevel": "ALL_EMPLOYEES",
      "status": "PENDING",
      "chunkCount": 0,
      "errorMessage": null,
      "uploadedBy": "uuid",
      "uploadedByName": "张明",
      "deduplicated": false,
      "createdAt": "2026-01-01T12:00:00Z",
      "updatedAt": "2026-01-01T12:00:00Z"
    }
    ```
- `GET /api/v1/documents` (Authenticated, RBAC-filtered; optional query params `status`, `category`, `accessLevel`, `q`) -> `DocumentResponse[]`
- `GET /api/v1/documents/{id}` (Authenticated, RBAC-checked) -> `DocumentResponse`
- `GET /api/v1/documents/{id}/chunks` (Authenticated, RBAC-checked) -> `DocumentChunkResponse[]`:
  ```json
  [
    {
      "id": "uuid",
      "documentId": "uuid",
      "documentTitle": "差旅管理与报销制度",
      "fileName": "02-travel-reimbursement-policy.md",
      "chunkIndex": 0,
      "pageNumber": 1,
      "sectionTitle": "2.2 酒店住宿费上限标准（元/晚，含税）",
      "paragraphIndex": 3,
      "content": "...",
      "tokenEstimate": 180,
      "accessLevel": "ALL_EMPLOYEES",
      "category": "TRAVEL"
    }
  ]
  ```
- `POST /api/v1/documents/{id}/retry` (Authenticated, RBAC-checked) -> `202 Accepted` `DocumentResponse`
- `DELETE /api/v1/documents/{id}` (Authenticated, `ADMIN` or document uploader) -> `204 No Content`

---

### 7.6 Hybrid Knowledge Retrieval (`/api/v1/knowledge/search`)

#### `POST /api/v1/knowledge/search` (Authenticated)
Request:
```json
{
  "query": "一线城市出差酒店住宿报销标准是多少？",
  "mode": "HYBRID",
  "topK": 5,
  "category": null,
  "accessLevel": null
}
```
Response `200 OK`:
```json
{
  "query": "一线城市出差酒店住宿报销标准是多少？",
  "mode": "HYBRID",
  "latencyMs": 38,
  "totalHits": 3,
  "results": [
    {
      "chunkId": "uuid",
      "documentId": "uuid",
      "documentTitle": "星辰智联科技有限公司差旅管理与报销制度",
      "fileName": "02-travel-reimbursement-policy.md",
      "accessLevel": "ALL_EMPLOYEES",
      "category": "TRAVEL",
      "pageNumber": 1,
      "sectionTitle": "2.2 酒店住宿费上限标准（元/晚，含税）",
      "paragraphIndex": 4,
      "chunkIndex": 2,
      "content": "...",
      "snippet": "...",
      "vectorScore": 0.82,
      "keywordScore": 0.91,
      "rrfScore": 0.0328,
      "finalScore": 0.88
    }
  ]
}
```

---

### 7.7 Conversations & Chat / SSE Streaming (`/api/v1/conversations/*`, `/api/v1/chat/*`)

- `GET /api/v1/conversations` -> `ConversationSummary[]` (`{ id, title, messageCount, createdAt, updatedAt }`)
- `POST /api/v1/conversations` -> Request `{ "title": "新对话" }` -> `201 Created` `ConversationSummary`
- `GET /api/v1/conversations/{id}` -> `{ id, title, createdAt, updatedAt, messages: ChatMessageDto[] }`
  - `ChatMessageDto`: `{ id, role, content, grounded, citations: CitationDto[], agentRunId, createdAt }`
- `PATCH /api/v1/conversations/{id}` -> Request `{ "title": "..." }` -> `200 OK` `ConversationSummary`
- `DELETE /api/v1/conversations/{id}` -> `204 No Content`

#### `POST /api/v1/chat/ask` (Authenticated, optional `Idempotency-Key` header)
Request:
```json
{
  "conversationId": null,
  "message": "公司的差旅住宿报销标准是多少？",
  "retrievalMode": "HYBRID",
  "topK": 5,
  "idempotencyKey": null
}
```
Response `200 OK` (`ChatAskResponse`):
```json
{
  "conversationId": "uuid",
  "messageId": "uuid",
  "runId": "uuid",
  "state": "COMPLETED",
  "answer": "根据《星辰智联科技有限公司差旅管理与报销制度》[1]：一线城市（北上广深）650元/晚...",
  "grounded": true,
  "citations": [
    {
      "index": 1,
      "chunkId": "uuid",
      "documentId": "uuid",
      "documentTitle": "星辰智联科技有限公司差旅管理与报销制度",
      "fileName": "02-travel-reimbursement-policy.md",
      "pageNumber": 1,
      "sectionTitle": "2.2 酒店住宿费上限标准（元/晚，含税）",
      "snippet": "...",
      "score": 0.88,
      "accessLevel": "ALL_EMPLOYEES"
    }
  ],
  "pendingApproval": null,
  "stepTraces": [
    {
      "id": "uuid",
      "stepOrder": 1,
      "fromState": "CREATED",
      "toState": "PLANNING",
      "stepName": "plan_execution",
      "toolName": null,
      "inputJson": "{}",
      "outputJson": "{\"action\":\"rag_search\"}",
      "status": "SUCCEEDED",
      "latencyMs": 5,
      "errorMessage": null,
      "createdAt": "2026-01-01T12:00:00Z"
    }
  ],
  "usage": {
    "promptTokens": 410,
    "completionTokens": 165,
    "totalTokens": 575,
    "estimatedCostUsd": 0.00016
  },
  "latencyMs": 285
}
```

#### `POST /api/v1/chat/stream` (Authenticated, `Accept: text/event-stream`)
Same JSON request body as `/api/v1/chat/ask`. Emits standard SSE frames:

| SSE `event:` | JSON `data:` Payload |
| :--- | :--- |
| `status` | `{ "runId": "uuid", "conversationId": "uuid", "state": "RETRIEVING", "stepName": "rag_search", "message": "检索企业知识库中..." }` |
| `citations` | `{ "runId": "uuid", "grounded": true, "citations": [ CitationDto ] }` |
| `token` | `{ "runId": "uuid", "delta": "一线城市" }` |
| `approval_required` | `{ "runId": "uuid", "approval": ApprovalRequestDto }` |
| `done` | Full `ChatAskResponse` object |
| `error` | `{ "code": "AI_NOT_CONFIGURED", "message": "...", "runId": "uuid" }` |

---

### 7.8 Agent Runs & Human Approvals (`/api/v1/agent/*`)

- `GET /api/v1/agent/runs` (Authenticated) -> `AgentRunSummary[]` (`{ id, conversationId, userId, userEmail, userMessage, state, currentStep, grounded, latencyMs, createdAt, updatedAt }`)
- `GET /api/v1/agent/runs/{runId}` (Authenticated) -> `AgentRunDetail` (`{ id, conversationId, userId, userMessage, state, currentStep, interruptRequested, checkpointJson, finalAnswer, grounded, errorMessage, latencyMs, stepTraces, pendingApproval, usage, createdAt, updatedAt }`)
- `POST /api/v1/agent/runs/{runId}/interrupt` (Authenticated) -> `200 OK` `AgentRunDetail` (state becomes `INTERRUPTED` with saved checkpoint)
- `POST /api/v1/agent/runs/{runId}/resume` (Authenticated, optional `Idempotency-Key`) -> `200 OK` `ChatAskResponse`
- `GET /api/v1/agent/approvals` (Authenticated, optional `?status=PENDING`) -> `ApprovalRequestDto[]`:
  ```json
  [
    {
      "id": "uuid",
      "runId": "uuid",
      "workspaceId": "uuid",
      "requestedBy": "uuid",
      "requestedByName": "李雷",
      "toolName": "publish_policy_notice",
      "actionSummary": "向全员发布《差旅报销标准更新通知》",
      "argumentsJson": "{\"title\":\"差旅报销标准更新通知\",\"audience\":\"ALL_EMPLOYEES\",\"content\":\"...\"}",
      "status": "PENDING",
      "reviewedBy": null,
      "reviewedByName": null,
      "reviewComment": null,
      "resultJson": null,
      "createdAt": "2026-01-01T12:00:00Z",
      "reviewedAt": null
    }
  ]
  ```
- `POST /api/v1/agent/approvals/{id}/decision` (`ADMIN` only, idempotent)
  - Request: `{ "approved": true, "comment": "内容合规，同意发布" }`
  - Response `200 OK`: `{ "approval": ApprovalRequestDto, "run": AgentRunDetail, "answer": "..." }`

---

### 7.9 Admin, Audit & Evaluation (`/api/v1/admin/*`)

- `GET /api/v1/admin/overview` (Authenticated) ->
  ```json
  {
    "totalDocuments": 5,
    "readyDocuments": 5,
    "processingDocuments": 0,
    "failedDocuments": 0,
    "totalChunks": 42,
    "totalUsers": 3,
    "totalConversations": 6,
    "totalQueries": 18,
    "pendingApprovals": 1,
    "avgRetrievalLatencyMs": 34.5,
    "totalTokens": 12450,
    "estimatedCostUsd": 0.0042
  }
  ```
- `GET /api/v1/admin/retrieval-logs` (Authenticated; `ADMIN` sees workspace logs, `MEMBER` sees own logs) -> `RetrievalLogDto[]` (`{ id, userId, userEmail, query, mode, topK, resultCount, topScore, grounded, latencyMs, createdAt }`)
- `GET /api/v1/admin/usage` (`ADMIN` only) -> `{ totalPromptTokens, totalCompletionTokens, totalTokens, estimatedCostUsd, requestCount, byOperation: [{ operation, count, totalTokens, estimatedCostUsd }], recentLogs: [...] }`
- `GET /api/v1/admin/evaluation` (`ADMIN` only) -> `{ totalCases, passedCases, groundedAccuracy, citationAccuracy, unanswerableRefusalRate, rbacLeakCount, crossTenantLeakCount, aiProvider, executedAt, results: [...] }`
