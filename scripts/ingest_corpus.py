#!/usr/bin/env python3
"""
Resumable, idempotent Enterprise Corpus uploader for Enterprise Knowledge Agent.

Features:
- Authenticates via POST /api/v1/auth/login (default: GLOBAL_ADMIN) with transient cold-start retries (502/503/504/timeout).
- Resolves each company's dedicated independent enterprise tenant workspace via GET /api/v1/workspaces
  and passes `targetWorkspaceId` on upload so external enterprises remain strictly isolated from StarLink Tech.
- Inspects existing documents via GET /api/v1/documents and skips any already-READY documents matched by
  (workspaceId, SHA-256 contentHash) or (workspaceId, title).
- Uploads each curated Markdown file via POST /api/v1/documents/upload with a deterministic
  Idempotency-Key header and polls GET /api/v1/documents/{id} until status == READY.
- Supports configurable concurrency (default 2) and prints final /api/v1/admin/overview totals.
"""

from __future__ import annotations

import argparse
import concurrent.futures
import hashlib
import json
import os
import sys
import threading
import time
from dataclasses import dataclass
from pathlib import Path
from typing import Any, Dict, List, Optional, Tuple

import requests

TRANSIENT_STATUS_CODES = {408, 425, 429, 500, 502, 503, 504}

COMPANY_TO_WORKSPACE_SLUG: Dict[str, str] = {
    "gitlab inc.": "gitlab-inc",
    "github inc.": "github-inc",
    "microsoft corporation": "microsoft-corp",
    "google llc": "google-llc",
    "posthog inc.": "posthog-inc",
    "basecamp / 37signals": "basecamp-37signals",
    "apple inc.": "apple-inc",
    "atlassian corporation": "atlassian-corp",
    "amazon.com inc.": "amazon-inc",
    "netflix inc.": "netflix-inc",
    "stripe inc.": "stripe-inc",
}


@dataclass
class UploadResult:
    filename: str
    title: str
    status: str  # SKIPPED, READY, FAILED, DRY_RUN
    chunks: int
    doc_id: Optional[str] = None
    workspace_label: str = ""
    elapsed_s: float = 0.0
    error: Optional[str] = None


def sha256_file(path: Path) -> str:
    h = hashlib.sha256()
    with path.open("rb") as f:
        for block in iter(lambda: f.read(65536), b""):
            h.update(block)
    return h.hexdigest()


def normalize_api_base(api_base: str) -> str:
    base = api_base.strip().rstrip("/")
    if base.endswith("/api/v1"):
        base = base[: -len("/api/v1")]
    return base


class ApiClient:
    def __init__(
        self,
        api_base: str,
        email: str,
        password: str,
        proxy: Optional[str] = None,
        request_timeout: float = 60.0,
        max_retries: int = 6,
    ) -> None:
        self.api_base = normalize_api_base(api_base)
        self.email = email
        self.password = password
        self.request_timeout = request_timeout
        self.max_retries = max_retries
        self.proxies = {"http": proxy, "https": proxy} if proxy else None
        self._token_lock = threading.Lock()
        self._token: Optional[str] = None
        self._local = threading.local()

    def _session(self) -> requests.Session:
        sess = getattr(self._local, "session", None)
        if sess is None:
            sess = requests.Session()
            sess.headers.update({"User-Agent": "EnterpriseKnowledgeIngest/1.0"})
            if self.proxies:
                sess.proxies.update(self.proxies)
            self._local.session = sess
        return sess

    def _request(
        self,
        method: str,
        path: str,
        *,
        auth: bool = True,
        headers: Optional[Dict[str, str]] = None,
        json_body: Any = None,
        data: Any = None,
        files: Any = None,
        params: Optional[Dict[str, Any]] = None,
        timeout: Optional[float] = None,
    ) -> requests.Response:
        url = f"{self.api_base}{path}"
        last_err: Optional[Exception] = None
        req_timeout = timeout or self.request_timeout

        for attempt in range(1, self.max_retries + 1):
            req_headers = dict(headers or {})
            if auth:
                token = self.get_token()
                req_headers["Authorization"] = f"Bearer {token}"
            try:
                resp = self._session().request(
                    method=method,
                    url=url,
                    headers=req_headers,
                    json=json_body,
                    data=data,
                    files=files,
                    params=params,
                    timeout=req_timeout,
                )
                if resp.status_code == 401 and auth and attempt < self.max_retries:
                    self.login(force=True)
                    continue
                if resp.status_code in TRANSIENT_STATUS_CODES and attempt < self.max_retries:
                    backoff = min(30.0, 2.0 * (1.7 ** (attempt - 1)))
                    print(
                        f"  [retry {attempt}/{self.max_retries}] {method} {path} -> HTTP {resp.status_code}, sleeping {backoff:.1f}s...",
                        flush=True,
                    )
                    time.sleep(backoff)
                    continue
                return resp
            except (requests.RequestException, OSError) as exc:
                last_err = exc
                if attempt < self.max_retries:
                    backoff = min(30.0, 2.0 * (1.7 ** (attempt - 1)))
                    print(
                        f"  [retry {attempt}/{self.max_retries}] {method} {path} -> {type(exc).__name__}: {exc}, sleeping {backoff:.1f}s...",
                        flush=True,
                    )
                    time.sleep(backoff)
                    continue
                raise

        if last_err:
            raise last_err
        raise RuntimeError(f"Exhausted retries for {method} {path}")

    def login(self, force: bool = False) -> str:
        with self._token_lock:
            if self._token and not force:
                return self._token
            resp = self._request(
                "POST",
                "/api/v1/auth/login",
                auth=False,
                json_body={"email": self.email, "password": self.password},
                timeout=90.0,
            )
            if resp.status_code != 200:
                raise RuntimeError(
                    f"Login failed ({resp.status_code}): {resp.text[:300]}"
                )
            payload = resp.json()
            token = payload.get("accessToken")
            if not token:
                raise RuntimeError(f"Login response missing accessToken: {payload}")
            self._token = token
            return token

    def get_token(self) -> str:
        if self._token:
            return self._token
        return self.login()

    def list_workspaces(self) -> List[Dict[str, Any]]:
        resp = self._request("GET", "/api/v1/workspaces")
        if resp.status_code != 200:
            raise RuntimeError(f"GET /api/v1/workspaces failed ({resp.status_code}): {resp.text[:300]}")
        return resp.json()

    def list_documents(self, workspace_id: Optional[str] = None) -> List[Dict[str, Any]]:
        params = {"workspaceId": workspace_id} if workspace_id else None
        resp = self._request("GET", "/api/v1/documents", params=params)
        if resp.status_code != 200:
            raise RuntimeError(f"GET /api/v1/documents failed ({resp.status_code}): {resp.text[:300]}")
        return resp.json()

    def get_document(self, doc_id: str) -> Dict[str, Any]:
        resp = self._request("GET", f"/api/v1/documents/{doc_id}")
        if resp.status_code != 200:
            raise RuntimeError(f"GET /api/v1/documents/{doc_id} failed ({resp.status_code}): {resp.text[:300]}")
        return resp.json()

    def retry_document(self, doc_id: str) -> Dict[str, Any]:
        resp = self._request("POST", f"/api/v1/documents/{doc_id}/retry")
        if resp.status_code not in (200, 202):
            raise RuntimeError(f"POST /api/v1/documents/{doc_id}/retry failed ({resp.status_code}): {resp.text[:300]}")
        return resp.json()

    def upload_document(
        self,
        file_path: Path,
        title: str,
        access_level: str,
        category: str,
        idempotency_key: str,
        target_workspace_id: Optional[str] = None,
    ) -> Dict[str, Any]:
        content = file_path.read_bytes()
        url = f"{self.api_base}/api/v1/documents/upload"
        last_err: Optional[Exception] = None

        for attempt in range(1, self.max_retries + 1):
            headers = {
                "Authorization": f"Bearer {self.get_token()}",
                "Idempotency-Key": idempotency_key,
            }
            files = {"file": (file_path.name, content, "text/markdown; charset=utf-8")}
            data: Dict[str, str] = {
                "title": title,
                "accessLevel": access_level,
                "category": category,
            }
            if target_workspace_id:
                data["targetWorkspaceId"] = target_workspace_id
            try:
                resp = self._session().post(
                    url,
                    headers=headers,
                    files=files,
                    data=data,
                    timeout=max(90.0, self.request_timeout),
                )
                if resp.status_code == 401 and attempt < self.max_retries:
                    self.login(force=True)
                    continue
                if resp.status_code in TRANSIENT_STATUS_CODES and attempt < self.max_retries:
                    backoff = min(30.0, 2.5 * (1.7 ** (attempt - 1)))
                    print(
                        f"  [retry {attempt}/{self.max_retries}] upload {file_path.name} -> HTTP {resp.status_code}, sleeping {backoff:.1f}s...",
                        flush=True,
                    )
                    time.sleep(backoff)
                    continue
                if resp.status_code not in (200, 201, 202):
                    raise RuntimeError(
                        f"Upload failed ({resp.status_code}) for {file_path.name}: {resp.text[:300]}"
                    )
                return resp.json()
            except (requests.RequestException, OSError) as exc:
                last_err = exc
                if attempt < self.max_retries:
                    backoff = min(30.0, 2.5 * (1.7 ** (attempt - 1)))
                    print(
                        f"  [retry {attempt}/{self.max_retries}] upload {file_path.name} -> {type(exc).__name__}: {exc}, sleeping {backoff:.1f}s...",
                        flush=True,
                    )
                    time.sleep(backoff)
                    continue
                raise

        if last_err:
            raise last_err
        raise RuntimeError(f"Upload exhausted retries for {file_path.name}")

    def get_admin_overview(self) -> Dict[str, Any]:
        resp = self._request("GET", "/api/v1/admin/overview")
        if resp.status_code != 200:
            raise RuntimeError(f"GET /api/v1/admin/overview failed ({resp.status_code}): {resp.text[:300]}")
        return resp.json()


def load_manifest(manifest_path: Path) -> Tuple[Path, List[Dict[str, Any]], Dict[str, Any]]:
    raw = json.loads(manifest_path.read_text(encoding="utf-8"))
    if isinstance(raw, list):
        docs = raw
        summary = {}
        base_dir = manifest_path.parent
    elif isinstance(raw, dict):
        docs = raw.get("documents", [])
        summary = raw.get("summary", {})
        docs_dir = raw.get("documentsDir")
        base_dir = (manifest_path.parent / docs_dir).resolve() if docs_dir else manifest_path.parent
    else:
        raise ValueError(f"Unsupported manifest structure in {manifest_path}")
    return base_dir, docs, summary


def resolve_doc_path(base_dir: Path, manifest_dir: Path, entry: Dict[str, Any]) -> Path:
    filename = entry["filename"]
    candidates = [
        base_dir / filename,
        manifest_dir / "enterprise-public" / filename,
        manifest_dir / filename,
        Path(filename),
    ]
    for p in candidates:
        if p.is_file():
            return p
    raise FileNotFoundError(f"Corpus file not found for manifest entry: {filename}")


def poll_until_ready(
    client: ApiClient,
    doc_id: str,
    poll_interval: float,
    poll_timeout: float,
    retry_once_on_fail: bool = True,
) -> Dict[str, Any]:
    deadline = time.monotonic() + poll_timeout
    retried = False
    while time.monotonic() < deadline:
        doc = client.get_document(doc_id)
        status = str(doc.get("status", "")).upper()
        if status == "READY":
            return doc
        if status == "FAILED":
            if retry_once_on_fail and not retried:
                retried = True
                client.retry_document(doc_id)
                time.sleep(poll_interval)
                continue
            return doc
        time.sleep(poll_interval)
    raise TimeoutError(f"Timed out after {poll_timeout:.0f}s waiting for document {doc_id} to reach READY")


def resolve_target_workspace(
    entry: Dict[str, Any],
    workspaces_by_slug: Dict[str, Dict[str, Any]],
    workspaces_by_name: Dict[str, Dict[str, Any]],
) -> Optional[Dict[str, Any]]:
    company = (entry.get("company") or "").strip().lower()
    if not company:
        return None
    slug = COMPANY_TO_WORKSPACE_SLUG.get(company)
    if slug and slug in workspaces_by_slug:
        return workspaces_by_slug[slug]
    if company in workspaces_by_name:
        return workspaces_by_name[company]
    for ws_name, ws in workspaces_by_name.items():
        if company in ws_name or ws_name in company:
            return ws
    return None


def process_one(
    idx: int,
    total: int,
    entry: Dict[str, Any],
    file_path: Path,
    client: ApiClient,
    existing_by_ws_hash: Dict[Tuple[str, str], Dict[str, Any]],
    existing_by_ws_title: Dict[Tuple[str, str], Dict[str, Any]],
    existing_by_hash: Dict[str, Dict[str, Any]],
    existing_by_title: Dict[str, Dict[str, Any]],
    target_workspace: Optional[Dict[str, Any]],
    poll_interval: float,
    poll_timeout: float,
    retry_failed: bool,
    dry_run: bool,
) -> UploadResult:
    t0 = time.monotonic()
    filename = file_path.name
    title = entry["title"]
    access_level = entry.get("accessLevel", "ALL_EMPLOYEES")
    category = entry.get("category", "GENERAL")
    file_hash = sha256_file(file_path)
    target_ws_id = target_workspace.get("id") if target_workspace else None
    ws_label = (target_workspace.get("slug") or target_workspace.get("name") or "") if target_workspace else "default"

    if target_ws_id:
        existing = existing_by_ws_hash.get((target_ws_id, file_hash)) or existing_by_ws_title.get(
            (target_ws_id, title.strip().lower())
        )
    else:
        existing = existing_by_hash.get(file_hash) or existing_by_title.get(title.strip().lower())
    if existing:
        ex_status = str(existing.get("status", "")).upper()
        ex_id = existing.get("id")
        ex_chunks = int(existing.get("chunkCount") or 0)
        if ex_status == "READY":
            return UploadResult(
                filename=filename,
                title=title,
                status="SKIPPED",
                chunks=ex_chunks,
                doc_id=ex_id,
                workspace_label=ws_label,
                elapsed_s=time.monotonic() - t0,
            )
        if ex_status in ("PENDING", "PARSING", "CHUNKING", "EMBEDDING") and ex_id:
            if dry_run:
                return UploadResult(filename, title, "DRY_RUN", int(entry.get("estimatedChunks", 0)), doc_id=ex_id, workspace_label=ws_label)
            final = poll_until_ready(client, ex_id, poll_interval, poll_timeout)
            if str(final.get("status", "")).upper() == "READY":
                return UploadResult(filename, title, "READY", int(final.get("chunkCount") or 0), doc_id=ex_id, workspace_label=ws_label, elapsed_s=time.monotonic() - t0)
            return UploadResult(filename, title, "FAILED", 0, doc_id=ex_id, workspace_label=ws_label, elapsed_s=time.monotonic() - t0, error=final.get("errorMessage"))
        if ex_status == "FAILED" and ex_id and retry_failed:
            if dry_run:
                return UploadResult(filename, title, "DRY_RUN", int(entry.get("estimatedChunks", 0)), doc_id=ex_id, workspace_label=ws_label)
            client.retry_document(ex_id)
            final = poll_until_ready(client, ex_id, poll_interval, poll_timeout, retry_once_on_fail=False)
            if str(final.get("status", "")).upper() == "READY":
                return UploadResult(filename, title, "READY", int(final.get("chunkCount") or 0), doc_id=ex_id, workspace_label=ws_label, elapsed_s=time.monotonic() - t0)
            return UploadResult(filename, title, "FAILED", 0, doc_id=ex_id, workspace_label=ws_label, elapsed_s=time.monotonic() - t0, error=final.get("errorMessage"))

    if dry_run:
        return UploadResult(
            filename=filename,
            title=title,
            status="DRY_RUN",
            chunks=int(entry.get("estimatedChunks", 0)),
            workspace_label=ws_label,
            elapsed_s=time.monotonic() - t0,
        )

    ws_scope_tag = target_ws_id[:8] if target_ws_id else "own"
    idem_key = f"corpus-{ws_scope_tag}-{file_hash[:20]}-{access_level[:5].lower()}"
    try:
        uploaded = client.upload_document(
            file_path=file_path,
            title=title,
            access_level=access_level,
            category=category,
            idempotency_key=idem_key,
            target_workspace_id=target_ws_id,
        )
        doc_id = uploaded["id"]
        if str(uploaded.get("status", "")).upper() == "READY":
            return UploadResult(
                filename=filename,
                title=title,
                status="SKIPPED" if uploaded.get("deduplicated") else "READY",
                chunks=int(uploaded.get("chunkCount") or 0),
                doc_id=doc_id,
                workspace_label=ws_label,
                elapsed_s=time.monotonic() - t0,
            )

        final = poll_until_ready(client, doc_id, poll_interval, poll_timeout)
        if str(final.get("status", "")).upper() == "READY":
            return UploadResult(
                filename=filename,
                title=title,
                status="READY",
                chunks=int(final.get("chunkCount") or 0),
                doc_id=doc_id,
                workspace_label=ws_label,
                elapsed_s=time.monotonic() - t0,
            )
        return UploadResult(
            filename=filename,
            title=title,
            status="FAILED",
            chunks=0,
            doc_id=doc_id,
            workspace_label=ws_label,
            elapsed_s=time.monotonic() - t0,
            error=final.get("errorMessage") or f"Terminal status={final.get('status')}",
        )
    except Exception as exc:
        return UploadResult(
            filename=filename,
            title=title,
            status="FAILED",
            chunks=0,
            workspace_label=ws_label,
            elapsed_s=time.monotonic() - t0,
            error=str(exc),
        )


def parse_args(argv: Optional[List[str]] = None) -> argparse.Namespace:
    parser = argparse.ArgumentParser(
        description="Idempotently upload curated enterprise corpus documents to Enterprise Knowledge Agent."
    )
    parser.add_argument(
        "--api-base",
        default=os.environ.get("EKA_API_BASE", "http://localhost:8080"),
        help="Backend API base URL (e.g. https://your-api.onrender.com or http://localhost:8080)",
    )
    parser.add_argument(
        "--email",
        default=os.environ.get("EKA_ADMIN_EMAIL", "global-admin@knowledge.demo"),
        help="Global Admin account email for login (default: global-admin@knowledge.demo)",
    )
    parser.add_argument(
        "--password",
        default=os.environ.get("EKA_ADMIN_PASSWORD", ""),
        help="Global Admin account password (or set EKA_ADMIN_PASSWORD env var)",
    )
    parser.add_argument(
        "--single-workspace",
        action="store_true",
        help="Upload all documents into the authenticated user's own workspace instead of routing per-company targetWorkspaceId",
    )
    parser.add_argument(
        "--manifest",
        default="corpus/manifest.json",
        help="Path to corpus manifest JSON (default: corpus/manifest.json)",
    )
    parser.add_argument(
        "--concurrency",
        type=int,
        default=2,
        help="Number of concurrent document uploads/pollers (default: 2)",
    )
    parser.add_argument(
        "--poll-interval",
        type=float,
        default=2.0,
        help="Seconds between status polls per document (default: 2.0)",
    )
    parser.add_argument(
        "--poll-timeout",
        type=float,
        default=240.0,
        help="Maximum seconds to wait for a document to become READY (default: 240)",
    )
    parser.add_argument(
        "--retry-failed",
        action="store_true",
        default=True,
        help="Automatically retry existing FAILED documents via POST /retry (default: enabled)",
    )
    parser.add_argument(
        "--no-retry-failed",
        action="store_false",
        dest="retry_failed",
        help="Do not retry existing FAILED documents",
    )
    parser.add_argument(
        "--proxy",
        default=None,
        help="Optional HTTP/HTTPS proxy URL (e.g. http://127.0.0.1:7897)",
    )
    parser.add_argument(
        "--limit",
        type=int,
        default=0,
        help="Optional limit on number of manifest documents to process (0 = all)",
    )
    parser.add_argument(
        "--dry-run",
        action="store_true",
        help="Validate manifest and existing documents without uploading anything",
    )
    return parser.parse_args(argv)


def main(argv: Optional[List[str]] = None) -> int:
    args = parse_args(argv)
    manifest_path = Path(args.manifest).resolve()
    if not manifest_path.is_file():
        print(f"ERROR: Manifest not found: {manifest_path}", file=sys.stderr)
        return 2

    base_dir, docs, summary = load_manifest(manifest_path)
    if args.limit > 0:
        docs = docs[: args.limit]

    resolved_items: List[Tuple[Dict[str, Any], Path]] = []
    for entry in docs:
        resolved_items.append((entry, resolve_doc_path(base_dir, manifest_path.parent, entry)))

    print(
        f"Loaded manifest: {len(resolved_items)} documents "
        f"(estimatedTotalChunks={summary.get('estimatedTotalChunks', 'N/A')})",
        flush=True,
    )

    if args.dry_run and not args.password:
        est_total = sum(int(e.get("estimatedChunks", 0)) for e, _ in resolved_items)
        print(f"[DRY-RUN local validation] All {len(resolved_items)} files present on disk; estimated chunks={est_total}")
        return 0

    if not args.password:
        print("ERROR: --password (or EKA_ADMIN_PASSWORD env var) is required.", file=sys.stderr)
        return 2

    client = ApiClient(
        api_base=args.api_base,
        email=args.email,
        password=args.password,
        proxy=args.proxy,
    )

    print(f"Authenticating against {client.api_base} as {args.email}...", flush=True)
    client.login()

    workspaces_by_slug: Dict[str, Dict[str, Any]] = {}
    workspaces_by_name: Dict[str, Dict[str, Any]] = {}
    if not args.single_workspace:
        try:
            workspaces = client.list_workspaces()
            for ws in workspaces:
                slug = (ws.get("slug") or "").strip().lower()
                name = (ws.get("name") or "").strip().lower()
                if slug:
                    workspaces_by_slug[slug] = ws
                if name:
                    workspaces_by_name[name] = ws
            print(
                f"Resolved {len(workspaces)} workspaces via GET /api/v1/workspaces (per-company tenant isolation active)",
                flush=True,
            )
        except Exception as exc:
            print(f"WARN: GET /api/v1/workspaces failed ({exc}); falling back to caller's default workspace.", file=sys.stderr)

    existing_docs = client.list_documents()
    existing_by_ws_hash: Dict[Tuple[str, str], Dict[str, Any]] = {}
    existing_by_ws_title: Dict[Tuple[str, str], Dict[str, Any]] = {}
    existing_by_hash: Dict[str, Dict[str, Any]] = {}
    existing_by_title: Dict[str, Dict[str, Any]] = {}
    for d in existing_docs:
        ws_id = d.get("workspaceId") or ""
        h = d.get("contentHash")
        if h:
            existing_by_hash[h] = d
            if ws_id:
                existing_by_ws_hash[(ws_id, h)] = d
        t = (d.get("title") or "").strip().lower()
        if t:
            existing_by_title[t] = d
            if ws_id:
                existing_by_ws_title[(ws_id, t)] = d

    print(
        f"Existing visible documents: {len(existing_docs)} "
        f"(READY={sum(1 for d in existing_docs if d.get('status') == 'READY')})",
        flush=True,
    )

    total = len(resolved_items)
    results: List[UploadResult] = []
    t_start = time.monotonic()

    max_workers = max(1, min(args.concurrency, 8))
    print(f"Starting corpus ingestion with concurrency={max_workers}...", flush=True)

    print_lock = threading.Lock()
    completed = 0

    def _run(pair: Tuple[int, Dict[str, Any], Path]) -> UploadResult:
        nonlocal completed
        idx, entry, fpath = pair
        target_ws = (
            None
            if args.single_workspace or len(workspaces_by_slug) <= 1
            else resolve_target_workspace(entry, workspaces_by_slug, workspaces_by_name)
        )
        res = process_one(
            idx=idx,
            total=total,
            entry=entry,
            file_path=fpath,
            client=client,
            existing_by_ws_hash=existing_by_ws_hash,
            existing_by_ws_title=existing_by_ws_title,
            existing_by_hash=existing_by_hash,
            existing_by_title=existing_by_title,
            target_workspace=target_ws,
            poll_interval=args.poll_interval,
            poll_timeout=args.poll_timeout,
            retry_failed=args.retry_failed,
            dry_run=args.dry_run,
        )
        with print_lock:
            completed += 1
            extra = f" err={res.error}" if res.error else ""
            ws_tag = f" [{res.workspace_label}]" if res.workspace_label else ""
            print(
                f"[{completed:02d}/{total:02d}] {res.status:7s} chunks={res.chunks:4d} "
                f"({res.elapsed_s:5.1f}s){ws_tag} {res.title}{extra}",
                flush=True,
            )
        return res

    work = [(i + 1, entry, fpath) for i, (entry, fpath) in enumerate(resolved_items)]
    with concurrent.futures.ThreadPoolExecutor(max_workers=max_workers) as ex:
        for res in ex.map(_run, work):
            results.append(res)

    ready_count = sum(1 for r in results if r.status == "READY")
    skipped_count = sum(1 for r in results if r.status == "SKIPPED")
    failed = [r for r in results if r.status == "FAILED"]
    elapsed = time.monotonic() - t_start

    print("\n=== INGESTION SUMMARY ===", flush=True)
    print(
        f"Processed={total} | Newly READY={ready_count} | Skipped(Already READY)={skipped_count} "
        f"| Failed={len(failed)} | Elapsed={elapsed:.1f}s",
        flush=True,
    )
    if failed:
        print("Failed documents:", flush=True)
        for f in failed:
            print(f"  - {f.filename}: {f.error}", flush=True)

    if not args.dry_run:
        try:
            overview = client.get_admin_overview()
            print("\n=== LIVE /api/v1/admin/overview ===", flush=True)
            print(
                json.dumps(
                    {
                        "globalScope": overview.get("globalScope"),
                        "workspaceCount": overview.get("workspaceCount"),
                        "totalDocuments": overview.get("totalDocuments"),
                        "readyDocuments": overview.get("readyDocuments"),
                        "processingDocuments": overview.get("processingDocuments"),
                        "failedDocuments": overview.get("failedDocuments"),
                        "totalChunks": overview.get("totalChunks"),
                    },
                    indent=2,
                    ensure_ascii=False,
                ),
                flush=True,
            )
        except Exception as exc:
            print(f"WARN: Failed to fetch /api/v1/admin/overview: {exc}", file=sys.stderr)

    return 1 if failed else 0


if __name__ == "__main__":
    sys.exit(main())
