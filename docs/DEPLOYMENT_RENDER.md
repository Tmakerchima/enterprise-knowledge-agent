# Deploying the Backend to Render (Blueprint: Spring Boot 3 + PostgreSQL 16)

This guide covers deploying the **Enterprise Knowledge Agent** backend (`backend/Dockerfile`) and managed PostgreSQL 16 database on **[Render](https://dashboard.render.com/)** using the repository root Blueprint [`render.yaml`](../render.yaml).

---

## 1. Verified Render Compatibility

All backend components are verified compatible with Render's Docker + Managed PostgreSQL runtime out of the box:

- **Internal `DATABASE_URL` without explicit port**: `DatabaseUrlEnvironmentPostProcessor` parses Render's `postgresql://user:pass@dpg-xxxx-a/dbname` connection string (`uri.getPort() == -1`) and defaults cleanly to port `5432` with `org.postgresql.Driver`.
- **Dynamic `PORT` binding**: `application.yml` binds `server.port: ${PORT:8080}`, matching Render's injected `PORT=10000`.
- **Free Tier 512 MB RAM Budget**: `render.yaml` sets `JAVA_TOOL_OPTIONS="-Xmx288m -Xms96m -XX:MaxMetaspaceSize=144m -XX:+UseSerialGC"` (empirically verified on Java 21 to override `-XX:MaxRAMPercentage=75.0`) and `DB_POOL_MAX=5` so Spring Boot 3 stays comfortably under 512 MB RSS.
- **Vector Store Auto-Detection (`APP_VECTOR_STORE_MODE=auto`)**: Uses native `PgVectorStore` if `pgvector` is enabled, or seamlessly falls back to `JdbcCosineVectorStore` on standard PostgreSQL 16.
- **Pre-Packaged Demo Corpus**: `backend/Dockerfile` builds from repo root `.` and bakes `/app/demo-docs` and `/app/eval` directly into the container image.

---

## 2. One-Click Blueprint Deployment Steps

1. Push this repository to GitHub (private or public).
2. Open **[Render Dashboard](https://dashboard.render.com/)** -> click **New +** -> **Blueprint**.
3. Connect your GitHub repository and select branch `main`. Render automatically detects root [`render.yaml`](../render.yaml) containing:
   - **PostgreSQL 16** (`enterprise-knowledge-db`, Free plan)
   - **Docker Web Service** (`enterprise-knowledge-backend`, Free plan, healthcheck `/api/health`)
4. When prompted for the `sync: false` demo passwords (`DEMO_GLOBAL_ADMIN_PASSWORD`, `DEMO_ADMIN_PASSWORD`, `DEMO_FINANCE_PASSWORD`, `DEMO_MEMBER_PASSWORD`), enter passwords of your choice (e.g., for testing demo accounts; never commit real passwords to Git; if `DEMO_GLOBAL_ADMIN_PASSWORD` / `DEMO_FINANCE_PASSWORD` / `DEMO_MEMBER_PASSWORD` are blank, `DemoWorkspaceSeeder` gracefully falls back to `DEMO_ADMIN_PASSWORD`).
   - `JWT_SECRET` is auto-generated securely by Render (`generateValue: true`).
   - *(Tip)* Choose the **Singapore** region if most users access from Asia/China.
5. Click **Apply** and wait for the initial Maven multi-stage Docker build (~3–5 min) and Flyway schema migration to complete.

---

## 3. Verify Backend Health

Once Render shows **Live** (e.g. `https://enterprise-knowledge-backend.onrender.com`), run:

```bash
curl -sS https://<your-render-service>.onrender.com/api/health
```

Expected response (`200 OK`):
```json
{
  "status": "UP",
  "database": "UP",
  "vectorStoreMode": "jdbc",
  "aiProvider": "local-test",
  "aiConfigured": false,
  "timestamp": "2026-01-01T12:00:00Z"
}
```

---

## 4. Connect Your Live Vercel Frontend

The frontend is already deployed on Vercel at `https://enterprise-knowledge-agent-beryl.vercel.app` (custom domain target: `https://knowledge.tmakerchima.cn`, both pre-whitelisted in `render.yaml`'s `CORS_ALLOWED_ORIGINS`).

Point Vercel to your new Render backend URL and redeploy:

```powershell
cd D:\antigravity\knowledgeAgent\frontend
$env:PATH = "C:\Users\saber\AppData\Local\nvm\v22.14.0;$env:APPDATA\npm;" + $env:PATH
vercel env add VITE_API_BASE_URL production
# Enter: https://<your-render-service>.onrender.com/api/v1
vercel deploy --prod --yes
```

---

## 5. Live LLM Configuration (DeepSeek / OpenAI-Compatible Split Provider)

`render.yaml` pre-configures **Split Chat / Embedding Provider** defaults for **DeepSeek (`deepseek-flash`)**:

| Variable | Default in `render.yaml` | Notes |
| :--- | :--- | :--- |
| `AI_PROVIDER` | `auto` | Activates live OpenAI-compatible chat whenever `AI_API_KEY` is non-blank; falls back transparently to `local-test` (`aiConfigured: false`) if empty |
| `AI_EMBEDDING_PROVIDER` | `local-test` | Routes embeddings to 384-dim `LocalTestAiClient` (compatible with existing `pgvector` vectors & providers like DeepSeek that omit `/v1/embeddings`) |
| `AI_BASE_URL` | `https://api.deepseek.com/v1` | Or `https://api.openai.com/v1` / Qwen / OpenRouter |
| `AI_CHAT_MODEL` | `deepseek-flash` | Any chat completion model supported by `AI_BASE_URL` |
| `AI_API_KEY` | *(set securely in Render Environment; `sync: false`)* | **Never commit real keys to Git** |
| `AI_PROMPT_COST_PER_1K` / `AI_COMPLETION_COST_PER_1K` | `0.00014` / `0.00028` | Token cost tracking rates |

Once `AI_API_KEY` is set in Render Dashboard -> `enterprise-knowledge-backend` -> **Environment**, `/api/health` will report `"aiProvider": "openai"`, `"aiConfigured": true`, `"chatModel": "deepseek-flash"`, and `"embeddingProvider": "local-test"`.

---

## 6. Render Free Tier Notes

- **Cold starts**: Render Free web services spin down after 15 minutes of inactivity; the first request after idle takes ~30–60s to wake.
- **Database expiration**: Render Free PostgreSQL databases expire after 30 days unless upgraded to a paid tier or backed by an external managed Postgres (Neon / Supabase) via `DATABASE_URL`.
- **Optional `pgvector`**: If your Render PostgreSQL instance supports `pgvector`, run `CREATE EXTENSION IF NOT EXISTS vector;` once and restart the backend; `APP_VECTOR_STORE_MODE=auto` will switch to `pgvector` automatically.
