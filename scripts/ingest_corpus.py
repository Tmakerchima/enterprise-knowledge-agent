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

# 开启更现代的类型注解写法，避免前后引用报错
from __future__ import annotations

# 导入标准工具箱：命令行解析、多线程池、算指纹、读写 JSON、读系统环境变量、计时和路径操作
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

# 导入 HTTP 发请求工具箱，用来和后端接口对话
import requests

# 这些 HTTP 状态码通常说明云端服务器正忙或刚睡醒，等几秒重试就能恢复
TRANSIENT_STATUS_CODES = {408, 425, 429, 500, 502, 503, 504}

# 公司名称到后端独立租户空间代号（slug）的对照表，确保每家公司进自己的保险箱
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


# 用来装“单份文档上传结果”的小成绩单结构体
@dataclass
class UploadResult:
    # 文件名（比如 01-gitlab-values.md）
    filename: str
    # 文档显示标题
    title: str
    # 最终状态：跳过、就绪、失败或干跑演练
    status: str  # SKIPPED, READY, FAILED, DRY_RUN
    # 这份文档切出了多少条知识切片
    chunks: int
    # 后端分配的文档编号（没上传时为空）
    doc_id: Optional[str] = None
    # 目标公司租户空间标签，方便在日志里一眼看清
    workspace_label: str = ""
    # 上传加解析一共花了多少秒
    elapsed_s: float = 0.0
    # 如果失败了，记录具体出错原因
    error: Optional[str] = None


# 给本地文件算一个独一无二的 SHA-256 指纹，内容一字不差指纹就完全相同
def sha256_file(path: Path) -> str:
    # 准备一台 SHA-256 指纹计算器
    h = hashlib.sha256()
    # 以二进制只读方式打开文件
    with path.open("rb") as f:
        # 每次读 64KB 一小块，大文件也不会撑爆内存
        for block in iter(lambda: f.read(65536), b""):
            # 把读到的字节喂给指纹计算器
            h.update(block)
    # 输出 64 位十六进制指纹字符串
    return h.hexdigest()


# 把用户传进来的后端网址整理干净，去掉末尾斜杠和多余的 /api/v1
def normalize_api_base(api_base: str) -> str:
    # 去掉首尾空格和末尾斜杠
    base = api_base.strip().rstrip("/")
    # 如果用户顺手带上了 /api/v1，就剥掉避免后面拼路径重复
    if base.endswith("/api/v1"):
        # 截掉末尾的 /api/v1
        base = base[: -len("/api/v1")]
    # 返回干净的根网址
    return base


# 专门和后端 API 打交道的“快递小哥”类，自带登录、拿通行证和自动重试
class ApiClient:
    # 初始化快递小哥，记住后端地址、账号密码、代理和超时设置
    def __init__(
        self,
        api_base: str,
        email: str,
        password: str,
        proxy: Optional[str] = None,
        request_timeout: float = 60.0,
        max_retries: int = 6,
    ) -> None:
        # 保存整理好的后端根地址
        self.api_base = normalize_api_base(api_base)
        # 保存登录邮箱
        self.email = email
        # 保存登录密码
        self.password = password
        # 保存单次网络请求最长等多久（秒）
        self.request_timeout = request_timeout
        # 保存遇到网络抖动最多重试几次
        self.max_retries = max_retries
        # 如果指定了代理地址，就配好 HTTP/HTTPS 代理字典
        self.proxies = {"http": proxy, "https": proxy} if proxy else None
        # 加一把线程锁，防止多线程同时抢着刷新登录通行证
        self._token_lock = threading.Lock()
        # 存当前有效的 JWT 数字通行证
        self._token: Optional[str] = None
        # 给每个线程分配各自独立的 HTTP 会话，避免互相打架
        self._local = threading.local()

    # 获取当前线程专属的 HTTP 会话（复用网络连接更快）
    def _session(self) -> requests.Session:
        # 先看当前线程有没有建好会话
        sess = getattr(self._local, "session", None)
        # 还没有的话就新建一个
        if sess is None:
            # 创建 requests 会话对象
            sess = requests.Session()
            # 贴上自定义客户端名字标签
            sess.headers.update({"User-Agent": "EnterpriseKnowledgeIngest/1.0"})
            # 如果设置了代理，就把代理挂到会话上
            if self.proxies:
                # 写入代理配置
                sess.proxies.update(self.proxies)
            # 存到当前线程的私人口袋里
            self._local.session = sess
        # 返回建好的会话
        return sess

    # 统一发送 HTTP 请求的方法，自带通行证挂载、401 重新登录和指数退避重试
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
        # 拼出完整请求网址
        url = f"{self.api_base}{path}"
        # 用来记住最后一次网络异常，重试全失败时抛出去
        last_err: Optional[Exception] = None
        # 如果这次调用单独指定了超时时间就用它，否则用默认值
        req_timeout = timeout or self.request_timeout

        # 按最大重试次数循环尝试发送请求
        for attempt in range(1, self.max_retries + 1):
            # 复制一份请求头，不污染外部传入的字典
            req_headers = dict(headers or {})
            # 需要登录态的接口，自动贴上 JWT 通行证
            if auth:
                # 拿到当前通行证
                token = self.get_token()
                # 放到 Authorization 请求头里
                req_headers["Authorization"] = f"Bearer {token}"
            # 尝试发请求并捕捉网络中断或超时
            try:
                # 用当前线程会话发真正的 HTTP 请求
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
                # 如果返回 401 说明通行证过期了，强制重新登录再试一次
                if resp.status_code == 401 and auth and attempt < self.max_retries:
                    # 强制重领新通行证
                    self.login(force=True)
                    # 跳到下一轮重试
                    continue
                # 如果碰到 502/503/504 等临时抖动，耐心等一会儿再重试
                if resp.status_code in TRANSIENT_STATUS_CODES and attempt < self.max_retries:
                    # 每次失败等待时间拉长 1.7 倍，最长不超过 30 秒
                    backoff = min(30.0, 2.0 * (1.7 ** (attempt - 1)))
                    # 打印重试提示，方便观察云端唤醒进度
                    print(
                        f"  [retry {attempt}/{self.max_retries}] {method} {path} -> HTTP {resp.status_code}, sleeping {backoff:.1f}s...",
                        flush=True,
                    )
                    # 按退避秒数暂停等待
                    time.sleep(backoff)
                    # 继续下一轮尝试
                    continue
                # 拿到稳定结果，直接返回响应
                return resp
            except (requests.RequestException, OSError) as exc:
                # 记下这次网络报错
                last_err = exc
                # 还有重试机会就退避等待后再来
                if attempt < self.max_retries:
                    # 计算指数退避等待秒数
                    backoff = min(30.0, 2.0 * (1.7 ** (attempt - 1)))
                    # 打印网络异常重试信息
                    print(
                        f"  [retry {attempt}/{self.max_retries}] {method} {path} -> {type(exc).__name__}: {exc}, sleeping {backoff:.1f}s...",
                        flush=True,
                    )
                    # 睡一会儿等网络恢复
                    time.sleep(backoff)
                    # 进入下一次重试
                    continue
                # 重试机会用光了，把异常原样抛出去
                raise

        # 如果循环结束且有记录异常，就抛出来
        if last_err:
            # 抛出最后一次错误
            raise last_err
        # 兜底报错：所有重试都用完了
        raise RuntimeError(f"Exhausted retries for {method} {path}")

    # 调用后端登录接口，换回一张 JWT 数字通行证
    def login(self, force: bool = False) -> str:
        # 上锁保护，防止多个线程同时重复登录
        with self._token_lock:
            # 已经有通行证且不是强制刷新，就直接复用
            if self._token and not force:
                # 返回现有通行证
                return self._token
            # 发登录 POST 请求（允许 90 秒，兼容免费服务器冷启动）
            resp = self._request(
                "POST",
                "/api/v1/auth/login",
                auth=False,
                json_body={"email": self.email, "password": self.password},
                timeout=90.0,
            )
            # 不是 200 就说明账号密码或服务出问题了，直接报错
            if resp.status_code != 200:
                # 截前 300 字错误内容方便排查
                raise RuntimeError(
                    f"Login failed ({resp.status_code}): {resp.text[:300]}"
                )
            # 把后端返回的 JSON 转成 Python 字典
            payload = resp.json()
            # 取出里面的 JWT 通行证字符串
            token = payload.get("accessToken")
            # 如果压根没返回通行证就报错
            if not token:
                # 提示响应结构不对
                raise RuntimeError(f"Login response missing accessToken: {payload}")
            # 存进内存供后续所有请求复用
            self._token = token
            # 返回新通行证
            return token

    # 获取当前通行证，没有的话就自动先登录一次
    def get_token(self) -> str:
        # 已有就直接拿来用
        if self._token:
            # 返回缓存的通行证
            return self._token
        # 没有就走登录流程
        return self.login()

    # 拉取当前账号有权看到的全部企业租户空间列表
    def list_workspaces(self) -> List[Dict[str, Any]]:
        # 调用全局/单租户工作区列表接口
        resp = self._request("GET", "/api/v1/workspaces")
        # 失败就报错提醒
        if resp.status_code != 200:
            # 抛出状态码和错误片段
            raise RuntimeError(f"GET /api/v1/workspaces failed ({resp.status_code}): {resp.text[:300]}")
        # 返回工作区字典列表
        return resp.json()

    # 拉取已经上传过的文档列表（可按指定租户空间过滤）
    def list_documents(self, workspace_id: Optional[str] = None) -> List[Dict[str, Any]]:
        # 传了 workspace_id 就拼到查询参数里
        params = {"workspaceId": workspace_id} if workspace_id else None
        # 请求文档列表接口
        resp = self._request("GET", "/api/v1/documents", params=params)
        # 不是 200 就报错
        if resp.status_code != 200:
            # 抛出错误详情
            raise RuntimeError(f"GET /api/v1/documents failed ({resp.status_code}): {resp.text[:300]}")
        # 返回文档列表
        return resp.json()

    # 查询单份文档的最新解析状态（用来轮询等到 READY）
    def get_document(self, doc_id: str) -> Dict[str, Any]:
        # 请求单份文档详情接口
        resp = self._request("GET", f"/api/v1/documents/{doc_id}")
        # 失败时报错
        if resp.status_code != 200:
            # 抛出错误详情
            raise RuntimeError(f"GET /api/v1/documents/{doc_id} failed ({resp.status_code}): {resp.text[:300]}")
        # 返回文档最新信息
        return resp.json()

    # 让后端把一份曾经解析失败的文档重新排队解析一次
    def retry_document(self, doc_id: str) -> Dict[str, Any]:
        # 调用重试接口
        resp = self._request("POST", f"/api/v1/documents/{doc_id}/retry")
        # 200 或 202 都算成功受理
        if resp.status_code not in (200, 202):
            # 否则抛错
            raise RuntimeError(f"POST /api/v1/documents/{doc_id}/retry failed ({resp.status_code}): {resp.text[:300]}")
        # 返回更新后的文档信息
        return resp.json()

    # 上传一份 Markdown 文档到指定公司租户空间，带幂等防重头和自动重试
    def upload_document(
        self,
        file_path: Path,
        title: str,
        access_level: str,
        category: str,
        idempotency_key: str,
        target_workspace_id: Optional[str] = None,
    ) -> Dict[str, Any]:
        # 一次性把本地文件内容读成字节
        content = file_path.read_bytes()
        # 拼出上传接口网址
        url = f"{self.api_base}/api/v1/documents/upload"
        # 记录最后一次网络异常
        last_err: Optional[Exception] = None

        # 循环尝试上传，应对云端短暂抖动
        for attempt in range(1, self.max_retries + 1):
            # 组装请求头：带通行证和“防手抖重复提交”幂等键
            headers = {
                "Authorization": f"Bearer {self.get_token()}",
                "Idempotency-Key": idempotency_key,
            }
            # 组装 multipart 文件字段
            files = {"file": (file_path.name, content, "text/markdown; charset=utf-8")}
            # 组装表单元数据：标题、权限级别和分类
            data: Dict[str, str] = {
                "title": title,
                "accessLevel": access_level,
                "category": category,
            }
            # 如果是全球管理员且指定了目标公司空间，就传给后端精准投递
            if target_workspace_id:
                # 写入目标租户空间 ID
                data["targetWorkspaceId"] = target_workspace_id
            # 尝试发 POST 上传请求
            try:
                # 发出 multipart 上传，超时至少给足 90 秒
                resp = self._session().post(
                    url,
                    headers=headers,
                    files=files,
                    data=data,
                    timeout=max(90.0, self.request_timeout),
                )
                # 401 说明通行证过期，重登再传
                if resp.status_code == 401 and attempt < self.max_retries:
                    # 强制刷新通行证
                    self.login(force=True)
                    # 重试上传
                    continue
                # 遇到临时网关错就退避等待再传
                if resp.status_code in TRANSIENT_STATUS_CODES and attempt < self.max_retries:
                    # 退避时间逐步拉长，最长 30 秒
                    backoff = min(30.0, 2.5 * (1.7 ** (attempt - 1)))
                    # 打印上传重试日志
                    print(
                        f"  [retry {attempt}/{self.max_retries}] upload {file_path.name} -> HTTP {resp.status_code}, sleeping {backoff:.1f}s...",
                        flush=True,
                    )
                    # 暂停等待
                    time.sleep(backoff)
                    # 进入下一次重试
                    continue
                # 200/201/202 以外都视为上传失败
                if resp.status_code not in (200, 201, 202):
                    # 抛出失败状态和原因
                    raise RuntimeError(
                        f"Upload failed ({resp.status_code}) for {file_path.name}: {resp.text[:300]}"
                    )
                # 上传成功，返回后端文档对象
                return resp.json()
            except (requests.RequestException, OSError) as exc:
                # 记住网络异常
                last_err = exc
                # 还有重试次数就退避后重传
                if attempt < self.max_retries:
                    # 计算等待秒数
                    backoff = min(30.0, 2.5 * (1.7 ** (attempt - 1)))
                    # 打印异常重试日志
                    print(
                        f"  [retry {attempt}/{self.max_retries}] upload {file_path.name} -> {type(exc).__name__}: {exc}, sleeping {backoff:.1f}s...",
                        flush=True,
                    )
                    # 等待片刻
                    time.sleep(backoff)
                    # 继续下一轮
                    continue
                # 次数耗尽抛出异常
                raise

        # 如果记录过网络异常就抛出来
        if last_err:
            # 抛出异常
            raise last_err
        # 兜底报错
        raise RuntimeError(f"Upload exhausted retries for {file_path.name}")

    # 拉取管理后台总览统计（看总文档数、总切片数、覆盖租户数）
    def get_admin_overview(self) -> Dict[str, Any]:
        # 请求总览接口
        resp = self._request("GET", "/api/v1/admin/overview")
        # 失败就报错
        if resp.status_code != 200:
            # 抛出错误片段
            raise RuntimeError(f"GET /api/v1/admin/overview failed ({resp.status_code}): {resp.text[:300]}")
        # 返回统计 JSON
        return resp.json()


# 读取 corpus/manifest.json 清单文件，拿到文档列表和所在目录
def load_manifest(manifest_path: Path) -> Tuple[Path, List[Dict[str, Any]], Dict[str, Any]]:
    # 用 UTF-8 读取并解析清单 JSON
    raw = json.loads(manifest_path.read_text(encoding="utf-8"))
    # 如果清单直接就是一个数组，就按同级目录处理
    if isinstance(raw, list):
        # 整个列表就是文档条目
        docs = raw
        # 没有额外汇总字段
        summary = {}
        # 默认在清单所在目录找文件
        base_dir = manifest_path.parent
    # 标准格式：带 documents、summary 和 documentsDir 的对象
    elif isinstance(raw, dict):
        # 取出文档条目数组
        docs = raw.get("documents", [])
        # 取出汇总信息
        summary = raw.get("summary", {})
        # 取出文档子目录名
        docs_dir = raw.get("documentsDir")
        # 拼出文档文件夹的绝对路径
        base_dir = (manifest_path.parent / docs_dir).resolve() if docs_dir else manifest_path.parent
    else:
        # 既不是数组也不是对象就报错
        raise ValueError(f"Unsupported manifest structure in {manifest_path}")
    # 返回文档目录、条目列表和汇总信息
    return base_dir, docs, summary


# 根据清单条目里的文件名，按候选目录顺序找到磁盘上的真实文件
def resolve_doc_path(base_dir: Path, manifest_dir: Path, entry: Dict[str, Any]) -> Path:
    # 取出条目里的文件名
    filename = entry["filename"]
    # 列出几个可能存放的位置依次排查
    candidates = [
        base_dir / filename,
        manifest_dir / "enterprise-public" / filename,
        manifest_dir / filename,
        Path(filename),
    ]
    # 逐个检查哪个路径真的存在文件
    for p in candidates:
        # 找到了就立刻返回
        if p.is_file():
            # 返回真实文件路径
            return p
    # 全都找不到就明确报错
    raise FileNotFoundError(f"Corpus file not found for manifest entry: {filename}")


# 定时轮询后端，直到这份文档异步切片+向量化变成 READY（或失败/超时）
def poll_until_ready(
    client: ApiClient,
    doc_id: str,
    poll_interval: float,
    poll_timeout: float,
    retry_once_on_fail: bool = True,
) -> Dict[str, Any]:
    # 算好最晚截止时间戳
    deadline = time.monotonic() + poll_timeout
    # 标记有没有自动补救重试过一次
    retried = False
    # 只要还没到截止时间就继续查询
    while time.monotonic() < deadline:
        # 向后端问这份文档现在处理到哪一步了
        doc = client.get_document(doc_id)
        # 转成大写方便统一比对状态
        status = str(doc.get("status", "")).upper()
        # 已经 READY，任务圆满结束！
        if status == "READY":
            # 返回就绪后的文档信息
            return doc
        # 如果中途失败，允许自动点一次“重试”挽救
        if status == "FAILED":
            # 开启了自动补救且还没试过，就重试一次
            if retry_once_on_fail and not retried:
                # 记下已经重试过，避免死循环
                retried = True
                # 通知后端重新解析
                client.retry_document(doc_id)
                # 稍等一会儿再问状态
                time.sleep(poll_interval)
                # 继续轮询
                continue
            # 还是失败就不再硬等，直接把失败结果返回
            return doc
        # 还在解析/分块/向量化中，歇几秒后再查
        time.sleep(poll_interval)
    # 超过最长时间还没好，抛出超时异常
    raise TimeoutError(f"Timed out after {poll_timeout:.0f}s waiting for document {doc_id} to reach READY")


# 根据清单条目里的公司名，找到后端对应的独立企业租户空间对象
def resolve_target_workspace(
    entry: Dict[str, Any],
    workspaces_by_slug: Dict[str, Dict[str, Any]],
    workspaces_by_name: Dict[str, Dict[str, Any]],
) -> Optional[Dict[str, Any]]:
    # 取出公司名并统一转小写方便比对
    company = (entry.get("company") or "").strip().lower()
    # 没写公司名就不指定目标租户
    if not company:
        # 返回空表示用默认空间
        return None
    # 先用对照表查标准租户代号（slug）
    slug = COMPANY_TO_WORKSPACE_SLUG.get(company)
    # 如果后端真的存在这个 slug 空间，直接命中！
    if slug and slug in workspaces_by_slug:
        # 返回匹配的工作区对象
        return workspaces_by_slug[slug]
    # 没命中 slug 再按精确名称匹配
    if company in workspaces_by_name:
        # 返回同名工作区
        return workspaces_by_name[company]
    # 最后做一次宽松包含匹配兜底
    for ws_name, ws in workspaces_by_name.items():
        # 只要名称互相包含就算匹配上
        if company in ws_name or ws_name in company:
            # 返回找到的工作区
            return ws
    # 实在找不到就返回空
    return None


# 处理单份文档的完整流程：查重跳过 -> 上传 -> 轮询等到 READY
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
    # 记下开始时间，方便算耗时
    t0 = time.monotonic()
    # 取出文件名、标题、权限级别和分类
    filename = file_path.name
    title = entry["title"]
    access_level = entry.get("accessLevel", "ALL_EMPLOYEES")
    category = entry.get("category", "GENERAL")
    # 算出本地文件的 SHA-256 指纹
    file_hash = sha256_file(file_path)
    # 取出目标公司租户的 ID 和好读的标签
    target_ws_id = target_workspace.get("id") if target_workspace else None
    ws_label = (target_workspace.get("slug") or target_workspace.get("name") or "") if target_workspace else "default"

    # 先检查云端是不是已经有这份文档了（多租户模式按“租户+指纹/标题”精准查重）
    if target_ws_id:
        # 在指定公司空间里查重
        existing = existing_by_ws_hash.get((target_ws_id, file_hash)) or existing_by_ws_title.get(
            (target_ws_id, title.strip().lower())
        )
    else:
        # 单空间模式直接按指纹或标题查重
        existing = existing_by_hash.get(file_hash) or existing_by_title.get(title.strip().lower())
    # 如果云端已经存在这份文档，根据它当前状态决定跳过、继续等还是重试
    if existing:
        # 取出旧文档状态、编号和切片数
        ex_status = str(existing.get("status", "")).upper()
        ex_id = existing.get("id")
        ex_chunks = int(existing.get("chunkCount") or 0)
        # 已经 READY 了就直接跳过，绝不重复上传
        if ex_status == "READY":
            # 返回 SKIPPED 成绩单
            return UploadResult(
                filename=filename,
                title=title,
                status="SKIPPED",
                chunks=ex_chunks,
                doc_id=ex_id,
                workspace_label=ws_label,
                elapsed_s=time.monotonic() - t0,
            )
        # 如果上次还在处理中，就接着等它跑完
        if ex_status in ("PENDING", "PARSING", "CHUNKING", "EMBEDDING") and ex_id:
            # 演练模式不发轮询请求
            if dry_run:
                # 返回演练结果
                return UploadResult(filename, title, "DRY_RUN", int(entry.get("estimatedChunks", 0)), doc_id=ex_id, workspace_label=ws_label)
            # 轮询直到处理结束
            final = poll_until_ready(client, ex_id, poll_interval, poll_timeout)
            # 成功变 READY 就报喜
            if str(final.get("status", "")).upper() == "READY":
                # 返回 READY 结果
                return UploadResult(filename, title, "READY", int(final.get("chunkCount") or 0), doc_id=ex_id, workspace_label=ws_label, elapsed_s=time.monotonic() - t0)
            # 没成功就记录错误原因
            return UploadResult(filename, title, "FAILED", 0, doc_id=ex_id, workspace_label=ws_label, elapsed_s=time.monotonic() - t0, error=final.get("errorMessage"))
        # 如果上次失败了且允许自动重试，就帮它重新触发解析
        if ex_status == "FAILED" and ex_id and retry_failed:
            # 演练模式不真调接口
            if dry_run:
                # 返回演练结果
                return UploadResult(filename, title, "DRY_RUN", int(entry.get("estimatedChunks", 0)), doc_id=ex_id, workspace_label=ws_label)
            # 触发后端重试
            client.retry_document(ex_id)
            # 等待重试结果
            final = poll_until_ready(client, ex_id, poll_interval, poll_timeout, retry_once_on_fail=False)
            # 救活成功就返回 READY
            if str(final.get("status", "")).upper() == "READY":
                # 返回 READY 结果
                return UploadResult(filename, title, "READY", int(final.get("chunkCount") or 0), doc_id=ex_id, workspace_label=ws_label, elapsed_s=time.monotonic() - t0)
            # 还是失败就如实汇报
            return UploadResult(filename, title, "FAILED", 0, doc_id=ex_id, workspace_label=ws_label, elapsed_s=time.monotonic() - t0, error=final.get("errorMessage"))

    # 如果是干跑演练模式，走到这里直接返回预计切片数，不真上传
    if dry_run:
        # 返回演练成绩单
        return UploadResult(
            filename=filename,
            title=title,
            status="DRY_RUN",
            chunks=int(entry.get("estimatedChunks", 0)),
            workspace_label=ws_label,
            elapsed_s=time.monotonic() - t0,
        )

    # 生成“租户+文件指纹+权限”组成的确定性幂等键，防止网络重发造成重复入库
    ws_scope_tag = target_ws_id[:8] if target_ws_id else "own"
    idem_key = f"corpus-{ws_scope_tag}-{file_hash[:20]}-{access_level[:5].lower()}"
    # 真正执行上传与轮询，捕获意外错误避免拖垮整批任务
    try:
        # 调用接口上传文件到对应公司空间
        uploaded = client.upload_document(
            file_path=file_path,
            title=title,
            access_level=access_level,
            category=category,
            idempotency_key=idem_key,
            target_workspace_id=target_ws_id,
        )
        # 拿到新创建的文档 ID
        doc_id = uploaded["id"]
        # 如果后端秒回 READY（比如命中去重），不用轮询直接结束
        if str(uploaded.get("status", "")).upper() == "READY":
            # 命中去重标 SKIPPED，新就绪标 READY
            return UploadResult(
                filename=filename,
                title=title,
                status="SKIPPED" if uploaded.get("deduplicated") else "READY",
                chunks=int(uploaded.get("chunkCount") or 0),
                doc_id=doc_id,
                workspace_label=ws_label,
                elapsed_s=time.monotonic() - t0,
            )

        # 否则耐心轮询直到异步分块和向量入库彻底完成
        final = poll_until_ready(client, doc_id, poll_interval, poll_timeout)
        # 最终 READY 返回成功结果
        if str(final.get("status", "")).upper() == "READY":
            # 返回 READY 成绩单
            return UploadResult(
                filename=filename,
                title=title,
                status="READY",
                chunks=int(final.get("chunkCount") or 0),
                doc_id=doc_id,
                workspace_label=ws_label,
                elapsed_s=time.monotonic() - t0,
            )
        # 最终不是 READY，记录后端返回的报错原因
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
        # 发生任何异常都包成 FAILED 成绩单返回，让其他文档继续传
        return UploadResult(
            filename=filename,
            title=title,
            status="FAILED",
            chunks=0,
            workspace_label=ws_label,
            elapsed_s=time.monotonic() - t0,
            error=str(exc),
        )


# 解析命令行参数，让脚本支持灵活配置网址、账号、并发数和干跑模式
def parse_args(argv: Optional[List[str]] = None) -> argparse.Namespace:
    # 创建命令行参数解析器
    parser = argparse.ArgumentParser(
        description="Idempotently upload curated enterprise corpus documents to Enterprise Knowledge Agent."
    )
    # 后端 API 根地址参数
    parser.add_argument(
        "--api-base",
        default=os.environ.get("EKA_API_BASE", "http://localhost:8080"),
        help="Backend API base URL (e.g. https://your-api.onrender.com or http://localhost:8080)",
    )
    # 登录邮箱参数（默认使用全球管理员账号）
    parser.add_argument(
        "--email",
        default=os.environ.get("EKA_ADMIN_EMAIL", "global-admin@knowledge.demo"),
        help="Global Admin account email for login (default: global-admin@knowledge.demo)",
    )
    # 登录密码参数（也可以通过环境变量 EKA_ADMIN_PASSWORD 传入）
    parser.add_argument(
        "--password",
        default=os.environ.get("EKA_ADMIN_PASSWORD", ""),
        help="Global Admin account password (or set EKA_ADMIN_PASSWORD env var)",
    )
    # 可选开关：如果只想把全部文档传进当前账号自己的空间就加这个参数
    parser.add_argument(
        "--single-workspace",
        action="store_true",
        help="Upload all documents into the authenticated user's own workspace instead of routing per-company targetWorkspaceId",
    )
    # 语料清单 JSON 路径参数
    parser.add_argument(
        "--manifest",
        default="corpus/manifest.json",
        help="Path to corpus manifest JSON (default: corpus/manifest.json)",
    )
    # 同时上传几份文档的并发数（默认 2，温和不打爆免费服务器）
    parser.add_argument(
        "--concurrency",
        type=int,
        default=2,
        help="Number of concurrent document uploads/pollers (default: 2)",
    )
    # 每次查询文档解析进度的间隔秒数
    parser.add_argument(
        "--poll-interval",
        type=float,
        default=2.0,
        help="Seconds between status polls per document (default: 2.0)",
    )
    # 单份文档最长等待解析的超时秒数
    parser.add_argument(
        "--poll-timeout",
        type=float,
        default=240.0,
        help="Maximum seconds to wait for a document to become READY (default: 240)",
    )
    # 默认遇到旧的失败文档自动帮它重试
    parser.add_argument(
        "--retry-failed",
        action="store_true",
        default=True,
        help="Automatically retry existing FAILED documents via POST /retry (default: enabled)",
    )
    # 关闭失败文档自动重试的开关
    parser.add_argument(
        "--no-retry-failed",
        action="store_false",
        dest="retry_failed",
        help="Do not retry existing FAILED documents",
    )
    # 可选网络代理地址
    parser.add_argument(
        "--proxy",
        default=None,
        help="Optional HTTP/HTTPS proxy URL (e.g. http://127.0.0.1:7897)",
    )
    # 可选测试限制：只传前 N 份文档（0 表示全部）
    parser.add_argument(
        "--limit",
        type=int,
        default=0,
        help="Optional limit on number of manifest documents to process (0 = all)",
    )
    # 干跑演练开关：只检查清单和本地文件，不真正上传
    parser.add_argument(
        "--dry-run",
        action="store_true",
        help="Validate manifest and existing documents without uploading anything",
    )
    # 解析并返回所有命令行参数
    return parser.parse_args(argv)


# 脚本主入口：读清单 -> 登录 -> 查租户与查重 -> 并发上传 -> 打印总览成绩单
def main(argv: Optional[List[str]] = None) -> int:
    # 解析命令行参数
    args = parse_args(argv)
    # 算出清单文件的绝对路径
    manifest_path = Path(args.manifest).resolve()
    # 找不到清单就直接报错退出
    if not manifest_path.is_file():
        # 输出错误提示到标准错误流
        print(f"ERROR: Manifest not found: {manifest_path}", file=sys.stderr)
        # 返回退出码 2 表示参数/文件缺失
        return 2

    # 读取清单内容，拿到文档目录、文档列表和汇总信息
    base_dir, docs, summary = load_manifest(manifest_path)
    # 如果指定了数量上限，就只截取前 N 条
    if args.limit > 0:
        # 截取前 limit 份文档
        docs = docs[: args.limit]

    # 预先把每条清单都对应到本地真实文件，有缺失在上传前就能立刻发现
    resolved_items: List[Tuple[Dict[str, Any], Path]] = []
    # 遍历每份文档条目解析路径
    for entry in docs:
        # 把（条目，文件路径）放进待处理列表
        resolved_items.append((entry, resolve_doc_path(base_dir, manifest_path.parent, entry)))

    # 打印已加载的文档数量和预计总切片数
    print(
        f"Loaded manifest: {len(resolved_items)} documents "
        f"(estimatedTotalChunks={summary.get('estimatedTotalChunks', 'N/A')})",
        flush=True,
    )

    # 如果是无密码干跑模式，核对完磁盘文件存在就直接返回成功
    if args.dry_run and not args.password:
        # 汇总所有文件的预计切片总数
        est_total = sum(int(e.get("estimatedChunks", 0)) for e, _ in resolved_items)
        # 打印本地校验通过信息
        print(f"[DRY-RUN local validation] All {len(resolved_items)} files present on disk; estimated chunks={est_total}")
        # 正常退出
        return 0

    # 真正连后端必须有密码，没填就报错退出
    if not args.password:
        # 提示需要 --password 或环境变量
        print("ERROR: --password (or EKA_ADMIN_PASSWORD env var) is required.", file=sys.stderr)
        # 返回错误码 2
        return 2

    # 创建后端 API 客户端
    client = ApiClient(
        api_base=args.api_base,
        email=args.email,
        password=args.password,
        proxy=args.proxy,
    )

    # 先登录拿 JWT 数字通行证
    print(f"Authenticating against {client.api_base} as {args.email}...", flush=True)
    client.login()

    # 准备两张查租户的字典：按代号查 和 按公司名查
    workspaces_by_slug: Dict[str, Dict[str, Any]] = {}
    workspaces_by_name: Dict[str, Dict[str, Any]] = {}
    # 没开单空间模式时，去后端拉取全部独立企业租户空间
    if not args.single_workspace:
        # 尝试拉取租户列表
        try:
            # 调用 GET /api/v1/workspaces
            workspaces = client.list_workspaces()
            # 把每个租户建进查找字典
            for ws in workspaces:
                # 取出小写 slug 和名称
                slug = (ws.get("slug") or "").strip().lower()
                name = (ws.get("name") or "").strip().lower()
                # 按 slug 建立索引
                if slug:
                    workspaces_by_slug[slug] = ws
                # 按名称建立索引
                if name:
                    workspaces_by_name[name] = ws
            # 打印解析出的租户数量
            print(
                f"Resolved {len(workspaces)} workspaces via GET /api/v1/workspaces (per-company tenant isolation active)",
                flush=True,
            )
        except Exception as exc:
            # 拉取失败时降级传进当前登录账号的默认空间
            print(f"WARN: GET /api/v1/workspaces failed ({exc}); falling back to caller's default workspace.", file=sys.stderr)

    # 拉取云端已有文档，建好查重索引，支持断点续传
    existing_docs = client.list_documents()
    existing_by_ws_hash: Dict[Tuple[str, str], Dict[str, Any]] = {}
    existing_by_ws_title: Dict[Tuple[str, str], Dict[str, Any]] = {}
    existing_by_hash: Dict[str, Dict[str, Any]] = {}
    existing_by_title: Dict[str, Dict[str, Any]] = {}
    # 遍历每份已有文档填充 4 张快速查重表
    for d in existing_docs:
        # 取出所属租户 ID 和内容指纹
        ws_id = d.get("workspaceId") or ""
        h = d.get("contentHash")
        # 有指纹就记进指纹查重表
        if h:
            existing_by_hash[h] = d
            # 同时记进“租户+指纹”组合表
            if ws_id:
                existing_by_ws_hash[(ws_id, h)] = d
        # 取出小写标题
        t = (d.get("title") or "").strip().lower()
        # 有标题就记进标题查重表
        if t:
            existing_by_title[t] = d
            # 同时记进“租户+标题”组合表
            if ws_id:
                existing_by_ws_title[(ws_id, t)] = d

    # 打印云端目前已有多少份文档处于 READY 状态
    print(
        f"Existing visible documents: {len(existing_docs)} "
        f"(READY={sum(1 for d in existing_docs if d.get('status') == 'READY')})",
        flush=True,
    )

    # 准备记录总任务数、每份结果和开始时间
    total = len(resolved_items)
    results: List[UploadResult] = []
    t_start = time.monotonic()

    # 把并发数安全限制在 1 到 8 之间，保护后端数据库连接池
    max_workers = max(1, min(args.concurrency, 8))
    print(f"Starting corpus ingestion with concurrency={max_workers}...", flush=True)

    # 加一把打印锁，防止多线程同时打印日志把行搅乱
    print_lock = threading.Lock()
    completed = 0

    # 单个工作线程的执行函数：确定目标公司空间 -> 上传轮询 -> 打印一行进度
    def _run(pair: Tuple[int, Dict[str, Any], Path]) -> UploadResult:
        # 引用外层已完成计数变量
        nonlocal completed
        # 拆出序号、清单条目和文件路径
        idx, entry, fpath = pair
        # 决定这份文档该进哪家公司的独立租户空间
        target_ws = (
            None
            if args.single_workspace or len(workspaces_by_slug) <= 1
            else resolve_target_workspace(entry, workspaces_by_slug, workspaces_by_name)
        )
        # 调用单份文档上传与轮询流程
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
        # 上锁按顺序整齐打印这一份文档的处理结果
        with print_lock:
            # 完成数加 1
            completed += 1
            # 如有报错拼接错误信息
            extra = f" err={res.error}" if res.error else ""
            # 拼接目标租户标签
            ws_tag = f" [{res.workspace_label}]" if res.workspace_label else ""
            # 打印单行进度条
            print(
                f"[{completed:02d}/{total:02d}] {res.status:7s} chunks={res.chunks:4d} "
                f"({res.elapsed_s:5.1f}s){ws_tag} {res.title}{extra}",
                flush=True,
            )
        # 返回处理结果对象
        return res

    # 给每份文档编好 1..N 的序号
    work = [(i + 1, entry, fpath) for i, (entry, fpath) in enumerate(resolved_items)]
    # 启动线程池并发执行全部上传任务
    with concurrent.futures.ThreadPoolExecutor(max_workers=max_workers) as ex:
        # 收集每个任务返回的成绩单
        for res in ex.map(_run, work):
            results.append(res)

    # 统计新就绪、跳过、失败数量和总耗时
    ready_count = sum(1 for r in results if r.status == "READY")
    skipped_count = sum(1 for r in results if r.status == "SKIPPED")
    failed = [r for r in results if r.status == "FAILED"]
    elapsed = time.monotonic() - t_start

    # 打印整批导入的最终汇总报告
    print("\n=== INGESTION SUMMARY ===", flush=True)
    print(
        f"Processed={total} | Newly READY={ready_count} | Skipped(Already READY)={skipped_count} "
        f"| Failed={len(failed)} | Elapsed={elapsed:.1f}s",
        flush=True,
    )
    # 如果有失败文档，逐个列出文件名和原因
    if failed:
        # 打印失败标题
        print("Failed documents:", flush=True)
        # 遍历打印每条失败原因
        for f in failed:
            print(f"  - {f.filename}: {f.error}", flush=True)

    # 非演练模式最后再拉一次后端总览，核对云端真实总文档数和总切片数
    if not args.dry_run:
        # 尝试拉取总览接口
        try:
            # 请求 /api/v1/admin/overview
            overview = client.get_admin_overview()
            # 打印格式化好的总览指标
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
            # 拉总览失败只警告，不影响上面的上传结果统计
            print(f"WARN: Failed to fetch /api/v1/admin/overview: {exc}", file=sys.stderr)

    # 有任何失败返回 1，全成功返回 0
    return 1 if failed else 0


# 当直接用 python scripts/ingest_corpus.py 运行时，从这里启动主流程
if __name__ == "__main__":
    # 把主函数返回码交给操作系统
    sys.exit(main())
