# Deploying the Backend to Railway (Spring Boot 3 + PostgreSQL + pgvector)

This guide covers deploying the **Enterprise Knowledge Agent** Java 21 / Spring Boot backend (`backend/`) and managed PostgreSQL database to **Railway**.

---

## 1. Prerequisites

- A [Railway](https://railway.com) account connected to your GitHub repository.
- An OpenAI-compatible API key (OpenAI, DeepSeek, Qwen/DashScope, OpenRouter, or OneAPI) for production chat completions and embeddings.
- A randomly generated 256-bit `JWT_SECRET` (at least 32 characters).

---

## 2. Provision PostgreSQL with `pgvector` on Railway

1. Create a new Railway project (e.g. `enterprise-knowledge-agent`).
2. Click **+ New -> Database -> Add PostgreSQL** (or deploy Railway's official **pgvector** template image `pgvector/pgvector:pg16`).
3. If using standard Railway PostgreSQL, connect via Railway's Database Query tab (or `psql`) and verify/enable `pgvector`:
   ```sql
   CREATE EXTENSION IF NOT EXISTS vector;
   SELECT extname, extversion FROM pg_extension WHERE extname = 'vector';
   ```
   > **Note on Automatic Fallback**: The backend defaults to `APP_VECTOR_STORE_MODE=auto`. When `pgvector` is installed in PostgreSQL, it automatically enables native `PgVectorStore` (`<=>` cosine operator). If `pgvector` is absent, it cleanly falls back to `JdbcCosineVectorStore` without crashing startup.

---

## 3. Deploy the Backend Service

1. Click **+ New -> GitHub Repo** and select this repository.
2. In the Backend Service **Settings**:
   - **Root Directory**: Leave as repository root `/` (unified Docker build context `.` matches both root [`railway.json`](../railway.json) and [`docker-compose.yml`](../docker-compose.yml), and packages `demo-docs/` and `eval/` into the image).
   - **Builder**: `Dockerfile` (`backend/Dockerfile`, configured in root [`railway.json`](../railway.json)).
   - **Healthcheck Path**: `/api/health` (timeout `120s`).
3. Generate a public domain under **Settings -> Networking -> Generate Domain** (e.g. `https://knowledge-api.up.railway.app`).

---

## 4. Required Railway Environment Variables

Configure these in the Backend Service **Variables** tab (NEVER commit real secrets to git):

| Variable | Recommended Value / Example | Required | Notes |
| :--- | :--- | :---: | :--- |
| `PORT` | `8080` | Yes | Railway injects `$PORT`; Spring binds `server.port=${PORT:8080}` |
| `SPRING_PROFILES_ACTIVE` | `prod` (or omit for default `application.yml`) | No | Production PostgreSQL profile |
| `DATABASE_URL` | `${{Postgres.DATABASE_URL}}` | Yes | Reference Railway Postgres service variable |
| `PGUSER` | `${{Postgres.PGUSER}}` | Yes | Used if `SPRING_DATASOURCE_URL` is constructed from PG vars |
| `PGPASSWORD` | `${{Postgres.PGPASSWORD}}` | Yes | Referenced from Postgres service |
| `APP_VECTOR_STORE_MODE` | `auto` | No | `auto` detects `pgvector` automatically (`pgvector` to force) |
| `JWT_SECRET` | `<32+ char random secret>` | **Yes** | Generate via `openssl rand -base64 48` |
| `JWT_EXPIRATION_MS` | `86400000` | No | 24 hours |
| `CORS_ALLOWED_ORIGINS` | `https://knowledge.tmakerchima.cn,http://localhost:5173` | **Yes** | Include your Vercel custom domain |
| `AI_PROVIDER` | `openai` | **Yes** | Use `openai` for all OpenAI-compatible providers |
| `AI_API_KEY` | `<your-provider-api-key>` | **Yes** | Never commit to git |
| `AI_BASE_URL` | `https://api.openai.com/v1` | Yes | Or DeepSeek/Qwen/OpenRouter compatible base URL |
| `AI_CHAT_MODEL` | `gpt-4o-mini` | Yes | Any chat model supported by `AI_BASE_URL` |
| `AI_EMBEDDING_MODEL` | `text-embedding-3-small` | Yes | Any embedding model supported by `AI_BASE_URL` |
| `AI_TIMEOUT_SECONDS` | `30` | No | Per-request timeout |
| `AI_MAX_RETRIES` | `2` | No | Exponential backoff retries for 429/5xx |
| `APP_DEMO_SEED_ENABLED` | `false` | No | Set `true` only if you want demo workspace auto-seeded (requires `DEMO_*_PASSWORD` vars) |

---

## 5. Post-Deploy Verification

Once Railway reports the deployment **Active**, run:

```bash
curl -sS https://<your-railway-domain>/api/health
```

Expected response:
```json
{
  "status": "UP",
  "database": "UP",
  "vectorStoreMode": "pgvector",
  "aiProvider": "openai",
  "aiConfigured": true,
  "timestamp": "2026-01-01T12:00:00Z"
}
```

### Troubleshooting
- **`aiConfigured: false` or HTTP 503 `AI_NOT_CONFIGURED`**: Verify `AI_PROVIDER=openai` and `AI_API_KEY` is set without leading/trailing whitespace.
- **`vectorStoreMode: "jdbc"` when expecting `"pgvector"`**: Confirm `CREATE EXTENSION IF NOT EXISTS vector;` succeeded on the target database, then restart the backend service.
- **CORS errors from `https://knowledge.tmakerchima.cn`**: Confirm `CORS_ALLOWED_ORIGINS` includes the exact origin `https://knowledge.tmakerchima.cn` (with `https://` and no trailing slash).
- **SSE streaming buffered**: Railway's edge proxy supports `text/event-stream`; ensure client uses `Accept: text/event-stream` and backend sends `X-Accel-Buffering: no` / `Cache-Control: no-cache`.
