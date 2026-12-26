# Enterprise Knowledge Agent — Interactive Demo & Walkthrough Guide

This guide walks through an end-to-end demonstration of **Enterprise Knowledge Agent** using the built-in fictional enterprise corpus for **星辰智联科技有限公司 (StarLink Tech Co., Ltd.)**.

---

## 1. Local Quick Start (Demo Mode — No External API Key Required)

To preview the entire application locally without configuring a paid LLM key, start the backend with the `local` profile, `AI_PROVIDER=local-test`, and `APP_DEMO_SEED_ENABLED=true`.

> **Honest Mode Disclosure**: `AI_PROVIDER=local-test` runs deterministic n-gram embeddings and extractive grounded synthesis over retrieved chunks with real citation & refusal rules. `/api/health` transparently reports `aiProvider: "local-test"` and `aiConfigured: false`. For real generative LLM responses, set `AI_PROVIDER=openai` and provide your own `AI_API_KEY`.

### Backend (Windows PowerShell 5.1)
```powershell
cd D:\antigravity\knowledgeAgent\backend
$env:SPRING_PROFILES_ACTIVE = "local"
$env:AI_PROVIDER = "local-test"
$env:APP_DEMO_SEED_ENABLED = "true"
$env:DEMO_GLOBAL_ADMIN_PASSWORD = "DemoAdmin!2026"
$env:DEMO_ADMIN_PASSWORD = "DemoAdmin!2026"
$env:DEMO_FINANCE_PASSWORD = "DemoFinance!2026"
$env:DEMO_MEMBER_PASSWORD = "DemoMember!2026"
mvn spring-boot:run
```

### Frontend (Windows PowerShell 5.1)
```powershell
cd D:\antigravity\knowledgeAgent\frontend
$env:PATH = "C:\Users\saber\AppData\Local\nvm\v22.14.0;" + $env:PATH
npm run dev
```

Open `http://localhost:5173`.

---

## 2. Pre-Seeded Demo Accounts & Strict 12-Tenant Isolation

When `APP_DEMO_SEED_ENABLED=true`, the backend seeds **4 role tiers** separating platform-wide administration from strict single-enterprise tenant isolation:

| Account Email | Role | Department | Tenant Scope & Accessible Documents |
| :--- | :--- | :--- | :--- |
| `global-admin@knowledge.demo` | `GLOBAL_ADMIN` | `GENERAL` | **All 12 independent enterprise workspaces** (`星辰智联科技` + 11 global enterprises = **53 docs / 2,551 chunks** when public corpus is loaded); cross-tenant search, tenant filter, and upload target selector |
| `admin@starlinktech.demo` | `ADMIN` | `GENERAL` | **Strict single-tenant (`星辰智联科技有限公司` ONLY)**: **5 documents (48 chunks)** (`ALL_EMPLOYEES` + `FINANCE` + `ADMIN_ONLY`), approve sensitive actions, manage StarLink users — **0 results** from other enterprises |
| `finance@starlinktech.demo` | `MEMBER` | `FINANCE` | **Strict single-tenant (`星辰智联科技有限公司` ONLY)**: **4 documents** (`ALL_EMPLOYEES` + `FINANCE`), blocked from `05-contract-management-policy.md` and all external tenants |
| `member@starlinktech.demo` | `MEMBER` | `ENGINEERING` | **Strict single-tenant (`星辰智联科技有限公司` ONLY)**: **3 documents** (`ALL_EMPLOYEES` only), blocked from `FINANCE`, `ADMIN_ONLY`, and all external tenants |

| Document File | Title | Access Level | Key Facts |
| :--- | :--- | :--- | :--- |
| `01-employee-handbook.md` | 员工手册 | `ALL_EMPLOYEES` | 09:30-18:30, 8/13/18天年假, 1天/月全薪病假, 12位密码/90天轮换 |
| `02-travel-reimbursement-policy.md` | 差旅管理与报销制度 | `ALL_EMPLOYEES` | 住宿: 一线 650元/晚, 新一线/省会 480元/晚, 其他 350元/晚 (高管+30%); 餐补: 一线 120元/天, 其他 90元/天; 15天报销截止 |
| `03-finance-expense-guidelines.md` | 财务报销与内控规范 | `FINANCE` | ≤3000部门经理, 3001-20000财务总监, >20000 CEO; 每月10日/25日打款; ≥1000元专票 |
| `04-product-aftersales-policy.md` | 产品售后服务与SLA政策 | `ALL_EMPLOYEES` | 7天无理由退货, 15天换货, 24个月质保; P1 2h / P2 8h / P3 24h SLA; 72h RCA |
| `05-contract-management-policy.md` | 合同管理与印章内控规范 | `ADMIN_ONLY` | >50,000元强制法务评审; 10年保存期; 保密违约金 20% 或最低 50万元 |

---

## 3. 7-Step Live Demo Script

### Step 1 — System Health & Architecture Status
- Visit `/` (Landing) and inspect the status pill (sourced live from `GET /api/health`) showing database status, `vectorStoreMode` (`pgvector` or `jdbc`), `aiProvider`, and `aiConfigured`.

### Step 2 — Grounded Multi-Turn Streaming Q&A with Citations
- Sign in as `member@starlinktech.demo` and navigate to **AI Chat (`/chat`)**.
- Ask: **`公司的差旅住宿报销标准是多少？`**
- Observe:
  - Live SSE agent state transitions (`PLANNING` -> `RETRIEVING` -> `SYNTHESIZING` -> `COMPLETED`).
  - Grounded answer stating 一线城市 650元/晚、新一线/省会 480元/晚、其他城市 350元/晚、高管上浮 30% with inline `[1]` citation chip.
  - Right-hand panel showing exact source (`02-travel-reimbursement-policy.md`, section heading, similarity score) and step-by-step **Agent Trace**.

### Step 3 — Anti-Hallucination Refusal (Unanswerable Question)
- Ask: **`公司食堂每周三的菜单是什么？`**
- Observe the explicit ungrounded warning banner (`grounded: false`) and honest refusal (`根据现有企业知识库资料，无法确认该问题`) with zero fabricated menu items.

### Step 4 — RBAC Document Permission Boundary
- Still logged in as `member@starlinktech.demo`, ask: **`合同管理规范中，保密违约金最低是多少？`**
- Observe that `05-contract-management-policy.md` (`ADMIN_ONLY`) is strictly filtered out at retrieval time — zero restricted chunks leak.
- Now sign out and sign in as `admin@starlinktech.demo`, ask the exact same question, and confirm the grounded answer cites `05-contract-management-policy.md` (**合同总额 20% 或最低 50万元**).

### Step 5 — Deterministic Agent Tool (`reimbursement_calculator`)
- Ask: **`帮我计算普通员工在一线城市出差3晚的住宿和餐补预算`**
- Observe in the **Agent Trace** tab: `PLANNING` -> `TOOL_VALIDATION` (JSON Schema validated) -> `TOOL_EXECUTING` (`reimbursement_calculator`) -> `SYNTHESIZING` -> exact deterministic breakdown (住宿上限 `650 × 3 = 1,950元` + 餐补 `120 × 4天 = 480元` 或按天数计算).

### Step 6 — Human-in-the-Loop Approval Gate (`publish_policy_notice`)
- Ask the agent to execute a sensitive action: **`请发布一条全员政策通知：提醒大家差旅报销须在出差结束后15天内提交`**
- Observe the run pauses in **`AWAITING_APPROVAL`** instead of executing blindly, rendering an interactive **Approval Request Card** with the validated action arguments.
- As `ADMIN`, click **Approve** (or review under `/history` -> Approvals) to complete execution idempotently and inspect the recorded audit trace.

### Step 7 — Document Upload, Hybrid Search & Multi-Tenant Isolation
- Visit **Documents (`/documents`)** to upload a new `.md`, `.txt`, `.pdf`, or `.docx` file and watch status progress (`PENDING -> PARSING -> CHUNKING -> EMBEDDING -> READY`). Re-uploading the same file demonstrates SHA-256 deduplication.
- Visit **Knowledge Base (`/knowledge`)** to compare `HYBRID`, `VECTOR`, and `KEYWORD` retrieval scores side-by-side.
- Register a brand-new enterprise workspace on `/auth` and query StarLink Tech's policies to verify **0 cross-tenant chunks leaked**.
