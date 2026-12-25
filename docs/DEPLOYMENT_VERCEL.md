# Deploying the Frontend to Vercel (`https://knowledge.tmakerchima.cn`)

This guide covers deploying the **Enterprise Knowledge Agent** Vue 3 + TypeScript + Vite SPA (`frontend/`) to **Vercel** and connecting the custom domain **`https://knowledge.tmakerchima.cn`**.

> **DNS Safety Notice**: This documentation provides **DNS configuration recommendations only**. No automated script or agent modifies DNS records for `tmakerchima.cn`. Perform DNS updates manually in your domain registrar / DNS provider console after reviewing the records below.

---

## 1. Prerequisites

- Backend deployed and reachable on Railway (see [`DEPLOYMENT_RAILWAY.md`](./DEPLOYMENT_RAILWAY.md)), e.g. `https://<your-railway-backend>.up.railway.app`.
- Backend `CORS_ALLOWED_ORIGINS` includes `https://knowledge.tmakerchima.cn`.
- A [Vercel](https://vercel.com) account connected to this GitHub repository.

---

## 2. Import Project in Vercel

1. In Vercel Dashboard, click **Add New... -> Project** and import this repository.
2. Configure **Project Settings**:
   - **Framework Preset**: `Vite`
   - **Root Directory**: `frontend`
   - **Build Command**: `npm run build`
   - **Output Directory**: `dist`
   - **Install Command**: `npm ci`
3. Verify `frontend/vercel.json` is present (handles Vue Router SPA fallback `/(.*) -> /index.html` and security headers).

---

## 3. Configure Environment Variables in Vercel

Under **Settings -> Environment Variables** (Production & Preview):

| Variable | Value | Notes |
| :--- | :--- | :--- |
| `VITE_API_BASE_URL` | `https://<your-railway-backend>.up.railway.app/api/v1` | Must end with `/api/v1` and use HTTPS |

> **Important**: `VITE_*` variables are embedded at Vite build time. Whenever you change `VITE_API_BASE_URL`, trigger a fresh Redeploy in Vercel.

---

## 4. Custom Domain Setup (`https://knowledge.tmakerchima.cn`) — DNS Recommendation Only

1. In Vercel Project **Settings -> Domains**, enter `knowledge.tmakerchima.cn` and click **Add**.
2. Vercel will display the exact DNS record required for verification. For a subdomain (`knowledge`), the standard recommended record is:

| Type | Host / Name | Value / Target (Recommended) | TTL |
| :--- | :--- | :--- | :--- |
| **CNAME** | `knowledge` | `cname.vercel-dns.com.` (or the project-specific CNAME target shown by Vercel) | Auto / 600 |

*(Note: Use an `A` record pointing to `76.76.21.21` only if configuring an apex/root domain; for subdomain `knowledge.tmakerchima.cn`, a `CNAME` record is recommended.)*

3. Add the recommended record manually in your DNS provider console (e.g. Alibaba Cloud DNS / Tencent DNSPod / Cloudflare). If using Cloudflare, set Proxy Status to **DNS Only (grey cloud)** during initial SSL certificate issuance.
4. Wait for DNS propagation (`dig CNAME knowledge.tmakerchima.cn` or `nslookup knowledge.tmakerchima.cn`). Vercel will automatically provision a Let's Encrypt TLS certificate for `https://knowledge.tmakerchima.cn`.

---

## 5. Post-Deploy Verification Checklist

1. Open `https://knowledge.tmakerchima.cn` and verify the Landing page renders over HTTPS with valid TLS.
2. Confirm the top status pill resolves `GET https://<railway-backend>/api/health` without CORS errors.
3. Reload deep SPA routes directly (e.g. `https://knowledge.tmakerchima.cn/chat`, `/documents`, `/settings`) to confirm `frontend/vercel.json` rewrites cleanly without HTTP 404.
4. Register a workspace or sign in, upload a policy document, and confirm SSE streaming (`/api/v1/chat/stream`) streams tokens smoothly with inline citations.
