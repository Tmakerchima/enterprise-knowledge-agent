# 给 12 岁小朋友也能秒懂的项目专业名词手册

> **阅读小贴士（专注友好版）**：不用从头硬背！每个词只有 **3 条短句**，想查哪个就点下面目录跳过去，30 秒就能看懂。

---

## 快速目录（按 4 个小板块找词）

- **一、找资料（AI 怎么翻书）**：[1. RAG](#1-rag检索增强生成) · [2. 分块与重叠](#2-chunking--overlap文档分块与重叠窗口) · [3. 文本向量化](#3-embedding文本向量化) · [4. 向量库与余弦相似度](#4-pgvector--cosine-similarity向量数据库与余弦相似度) · [5. 关键词检索 BM25](#5-bm25--keyword-search关键词检索) · [6. 混合检索](#6-hybrid-search混合检索) · [7. 倒数排名融合 RRF](#7-rrfreciprocal-rank-fusion倒数排名融合) · [8. 重排器 Reranker](#8-reranker重排器)
- **二、AI 怎么干活与说话**：[9. 溯源与防幻觉](#9-grounded--anti-hallucination溯源依据与防幻觉拒答) · [10. 流式输出 SSE](#10-sse-streaming流式输出) · [11. 智能体与状态机](#11-ai-agent--state-machine智能体与显式状态机) · [12. 工具调用与参数体检表](#12-tool-calling--json-schema工具调用与参数体检表) · [13. 人工审批门控](#13-human-in-the-loop人工审批门控)
- **三、锁、钥匙与防手抖**：[14. 幂等性与文件指纹](#14-idempotency--sha-256幂等性与文件指纹) · [15. 数字通行证 JWT](#15-jwt数字通行证) · [16. 多租户隔离](#16-multi-tenant-isolation多租户隔离) · [17. 角色权限与全球管理员](#17-rbac--global_admin角色权限控制与全球管理员)
- **四、上云运行与分工**：[18. 对话与向量分离](#18-split-chat--embedding-provider对话与向量分离) · [19. 数据库迁移与原子事务](#19-flyway--acid-transaction数据库迁移脚本与原子事务) · [20. 跨域、域名与冷启动](#20-corscname-dns--cold-start跨域门卫域名指路牌与免费服务器午休唤醒)

---

## 一、找资料：AI 怎么翻书（RAG 核心 8 词）

### 1. RAG（检索增强生成）
- **一句话秒懂**：就是让 AI **开卷考试**——先去公司的资料库翻书找到原话，再照着原话回答你，而不是靠死记硬背瞎蒙。
- **举个例子**：你问“一线城市出差住酒店能报多少钱？”，AI 先翻出《差旅报销制度》里的“650元/晚”，再整理成答案并标上出处 `[1]`。
- **代码在哪**：[`HybridRetrievalService.java`](../backend/src/main/java/com/enterprise/knowledge/rag/HybridRetrievalService.java) · [`AgentExecutionService.java`](../backend/src/main/java/com/enterprise/knowledge/agent/AgentExecutionService.java)

---

### 2. Chunking & Overlap（文档分块与重叠窗口）
- **一句话秒懂**：把一整本厚书撕成一页页 **650 字左右的知识小卡片（Chunk）**，并且相邻两张卡片留一段 **120 字的“重合小尾巴”（Overlap）**。
- **举个例子**：如果一句话刚好跨在两张卡片中间，有了“重合小尾巴”，就不会把“一线城市 650 元”切成两半导致漏掉关键数字。
- **代码在哪**：[`SemanticTextChunker.java`](../backend/src/main/java/com/enterprise/knowledge/document/chunker/SemanticTextChunker.java)

---

### 3. Embedding（文本向量化）
- **一句话秒懂**：给每一张知识卡片算出一串数字，就像给每段话标上 **“藏宝图坐标”**；意思越接近的两句话，坐标在地图上靠得越近。
- **举个例子**：“出差住酒店怎么报销”和“差旅住宿上限标准”虽然字不完全一样，但它们的“坐标”离得特别近，所以能一眼互相认出来。
- **代码在哪**：[`AiModelClient.java`](../backend/src/main/java/com/enterprise/knowledge/ai/AiModelClient.java) · [`LocalTestAiClient.java`](../backend/src/main/java/com/enterprise/knowledge/ai/LocalTestAiClient.java)

---

### 4. pgvector & Cosine Similarity（向量数据库与余弦相似度）
- **一句话秒懂**：**pgvector** 是 PostgreSQL 数据库装上的“坐标雷达插件”，**余弦相似度** 用来量两个坐标箭头指的方向有多像（`1.0` 是完全同方向，`0` 是毫不相干）。
- **举个例子**：把用户问题变成一根箭头，雷达用 `<=>` 符号一扫全库 2,551 张卡片，瞬间挑出方向最一致的前几张。
- **代码在哪**：[`PgVectorStore.java`](../backend/src/main/java/com/enterprise/knowledge/rag/PgVectorStore.java) · [`JdbcCosineVectorStore.java`](../backend/src/main/java/com/enterprise/knowledge/rag/JdbcCosineVectorStore.java)

---

### 5. BM25 / Keyword Search（关键词检索）
- **一句话秒懂**：就像翻书尾的关键词索引，专门数 **“原字原词出现了几次”**，越稀有的专有名词分值越高。
- **举个例子**：你搜 `P1`、`650` 或 `Keeper Test` 这种精确字眼时，BM25 能像狙击枪一样直接命中原文，绝不跑偏。
- **代码在哪**：[`LexicalScorer.java`](../backend/src/main/java/com/enterprise/knowledge/rag/LexicalScorer.java) · [`BilingualQueryExpander.java`](../backend/src/main/java/com/enterprise/knowledge/rag/BilingualQueryExpander.java)

---

### 6. Hybrid Search（混合检索）
- **一句话秒懂**：**既看“意思像不像（向量）”，又看“字眼对不对（关键词）”**，两套方法一起找，上了双保险。
- **举个例子**：问“Apple 礼品收受规定”时，向量负责理解“礼品/商业行为”的意思，关键词负责锁定 `Apple` 和 `gifts`，合起来准得多。
- **代码在哪**：[`HybridRetrievalService.java`](../backend/src/main/java/com/enterprise/knowledge/rag/HybridRetrievalService.java)

---

### 7. RRF（Reciprocal Rank Fusion，倒数排名融合）
- **一句话秒懂**：两位评委（向量评委 + 关键词评委）各自给卡片排好名次，不用纠结打分单位不同，直接用 **`1 / (60 + 名次)`** 把两张榜单公平合成一张总榜。
- **12 岁也能秒算的小例子**：
  - 卡片 A：向量排 **第 1 名**、关键词排 **第 2 名** -> 总分 = `1/(60+1) + 1/(60+2)` = `0.0164 + 0.0161` = **`0.0325`**（双科全能，稳拿冠军！）
  - 卡片 B：向量排 **第 1 名**、关键词排 **第 50 名** -> 总分 = `1/(60+1) + 1/(60+50)` = `0.0164 + 0.0091` = **`0.0255`**（偏科选手排在后面）
- **代码在哪**：[`HybridRetrievalService.java`](../backend/src/main/java/com/enterprise/knowledge/rag/HybridRetrievalService.java)

---

### 8. Reranker（重排器）
- **一句话秒懂**：初赛挑出候选卡片后，请一位 **“决赛复审裁判”** 再细看一遍，把标题和章节最贴题的卡片顶到最前面。
- **举个例子**：如果两张卡片内容都提到了“出差”，但其中一张的小标题直接叫《2.2 酒店住宿费上限标准》，重排器就会给它额外加分排第一。
- **代码在哪**：[`LexicalBoostReranker.java`](../backend/src/main/java/com/enterprise/knowledge/rag/LexicalBoostReranker.java)

---

## 二、AI 怎么干活与说话（Agent 核心 5 词）

### 9. Grounded & Anti-Hallucination（溯源依据与防幻觉拒答）
- **一句话秒懂**：**Grounded（有依据）** 表示每句话都能找到原文档 `[1]`、`[2]` 佐证；**防幻觉拒答** 表示如果书里没写，AI 必须老实说“无法确认”，绝不胡编乱造。
- **举个例子**：问“公司食堂每周三菜单是什么？”，知识库里根本没有食堂菜谱，系统立刻标出 `grounded = false` 并礼貌拒答，绝不瞎编“宫保鸡丁”。
- **代码在哪**：[`PromptBuilder.java`](../backend/src/main/java/com/enterprise/knowledge/rag/PromptBuilder.java) · [`AgentExecutionService.java`](../backend/src/main/java/com/enterprise/knowledge/agent/AgentExecutionService.java)

---

### 10. SSE Streaming（流式输出）
- **一句话秒懂**：Server-Sent Events 就像 **“接水管”或“打字机”**，后端 AI 每想出几个字就顺着水管立刻流到网页上，不用干等 10 秒才一次性弹出来。
- **举个例子**：提问后你能实时看到状态从“检索中 -> 生成中”跳动，文字一个字一个字流畅打出来，还能随时点“中断”。
- **代码在哪**：[`ChatController.java`](../backend/src/main/java/com/enterprise/knowledge/agent/ChatController.java) · [`client.ts`](../frontend/src/api/client.ts)

---

### 11. AI Agent & State Machine（智能体与显式状态机）
- **一句话秒懂**：**Agent（智能体）** 是会自己决定“该查书、该算账、还是该请示老板”的 AI 助手；**显式状态机** 是给它画好的 **10 站固定地铁路线**，必须按规矩走，不能乱跳站。
- **举个例子**：路线固定为 `创建 -> 规划 -> 参数体检 -> 检索/执行工具 -> 等待审批 -> 总结 -> 完成`；谁想从“创建”直接跳到“完成”会被系统当场拦下。
- **代码在哪**：[`AgentRunState.java`](../backend/src/main/java/com/enterprise/knowledge/domain/enums/AgentRunState.java) · [`AgentStateMachine.java`](../backend/src/main/java/com/enterprise/knowledge/agent/AgentStateMachine.java)

---

### 12. Tool Calling & JSON Schema（工具调用与参数体检表）
- **一句话秒懂**：光靠嘴算账容易算错，所以我们给 AI 配了 **专用小工具（如差旅计算器）**；**JSON Schema** 就是调用工具前的 **“参数体检表”**，数字范围不对直接打回。
- **举个例子**：让 AI 算“一线城市出差 3 晚预算”，它会先按体检表确认 `cityTier` 合法、`nights = 3` 在 1~60 之间，再交给计算器精准算出 `650 × 3 = 1,950 元`。
- **代码在哪**：[`ToolArgumentValidator.java`](../backend/src/main/java/com/enterprise/knowledge/agent/tool/ToolArgumentValidator.java) · [`ReimbursementCalculatorTool.java`](../backend/src/main/java/com/enterprise/knowledge/agent/tool/ReimbursementCalculatorTool.java)

---

### 13. Human-in-the-Loop（人工审批门控）
- **一句话秒懂**：遇到“向全公司发通知”这种高风险大事，AI **必须自动踩刹车按暂停键**（进入 `AWAITING_APPROVAL`），等人类管理员点“批准”后才能真的执行。
- **举个例子**：普通员工让 AI 发全员政策通知时，AI 只会递上一张审批申请卡片，就算中途点“中断再恢复”也绝不可能绕过管理员偷跑。
- **代码在哪**：[`PublishPolicyNoticeTool.java`](../backend/src/main/java/com/enterprise/knowledge/agent/tool/PublishPolicyNoticeTool.java) · [`AgentExecutionService.java`](../backend/src/main/java/com/enterprise/knowledge/agent/AgentExecutionService.java)

---

## 三、锁、钥匙与防手抖（安全与数据隔离 4 词）

### 14. Idempotency & SHA-256（幂等性与文件指纹）
- **一句话秒懂**：**幂等性** 保证你手抖连点两次按钮，后台只执行一次；**SHA-256** 是给文件内容算出来的 **“独一无二数字指纹”**，用来防重复上传。
- **举个例子**：把同一份《员工手册》不小心上传两遍，后端一比对 SHA-256 指纹发现一模一样，就直接告诉你“已存在”，不会白存两份重复数据。
- **代码在哪**：[`IdempotencyService.java`](../backend/src/main/java/com/enterprise/knowledge/agent/IdempotencyService.java) · [`DocumentService.java`](../backend/src/main/java/com/enterprise/knowledge/document/DocumentService.java)

---

### 15. JWT（数字通行证）
- **一句话秒懂**：JSON Web Token 就像进游乐园时领的 **“带防伪钢印手环”**，上面写着你是谁、哪家公司、什么职位，每次发请求亮一下手环就能通行。
- **举个例子**：如果有人想偷偷把通行证上的 `MEMBER` 改成 `ADMIN`，防伪签名立刻对不上，门卫当场拒之门外。
- **代码在哪**：[`JwtService.java`](../backend/src/main/java/com/enterprise/knowledge/security/JwtService.java)

---

### 16. Multi-Tenant Isolation（多租户隔离）
- **一句话秒懂**：同一栋写字楼（同一套系统）里住着 **12 家不同的公司（租户）**，每家公司都有自己独立的保险箱（`workspace_id`），钥匙互不通用。
- **举个例子**：星辰智联的管理员只能看到星辰智联的 5 份文档，搜 GitLab、Netflix 或 Apple 的制度会严格返回 **0 条结果**，绝不串台泄密。
- **代码在哪**：[`AccessControlService.java`](../backend/src/main/java/com/enterprise/knowledge/security/AccessControlService.java) · [`DemoWorkspaceSeeder.java`](../backend/src/main/java/com/enterprise/knowledge/admin/DemoWorkspaceSeeder.java)

---

### 17. RBAC & `GLOBAL_ADMIN`（角色权限控制与全球管理员）
- **一句话秒懂**：**RBAC** 是“按身份发不同钥匙”——普通员工开公共柜（`ALL_EMPLOYEES`）、财务多开财务柜（`FINANCE`）、公司管理员开全公司柜（`ADMIN_ONLY`）；**`GLOBAL_ADMIN`** 则是整个写字楼的 **“园区总物业”**，可以巡视全部 12 家公司。
- **举个例子**：普通员工问“保密违约金最低赔多少？”时，系统在查库那一步就把 `ADMIN_ONLY` 合同屏蔽掉了；但全球管理员和本公司管理员可以正常查阅。
- **代码在哪**：[`UserRole.java`](../backend/src/main/java/com/enterprise/knowledge/domain/enums/UserRole.java) · [`AccessControlService.java`](../backend/src/main/java/com/enterprise/knowledge/security/AccessControlService.java)

---

## 四、上云运行与分工（工程与部署 3 词）

### 18. Split Chat / Embedding Provider（对话与向量分离）
- **一句话秒懂**：把“回答问题”和“给文档算坐标”拆给两个帮手干——请 **DeepSeek（`deepseek-flash`）当嘴巴**写出流利中文回答，请 **本地 384 维向量引擎当图书管理员**快速找书。
- **举个例子**：因为 DeepSeek 官方不提供向量接口（调 `/v1/embeddings` 会 404），拆开后既能享受超便宜聪明的 DeepSeek 回答，又能完美兼容数据库里已有的 2,551 条 `pgvector` 向量。
- **代码在哪**：[`CompositeAiModelClient.java`](../backend/src/main/java/com/enterprise/knowledge/ai/CompositeAiModelClient.java) · [`AiProviderConfig.java`](../backend/src/main/java/com/enterprise/knowledge/ai/AiProviderConfig.java)

---

### 19. Flyway & ACID Transaction（数据库迁移脚本与原子事务）
- **一句话秒懂**：**Flyway** 像数据库自带的“装修施工蓝图”，程序一启动就自动建好全部 12 张表；**原子事务（ACID）** 保证搬家时 **“要么全部搬完，要么全部退回原位”**，绝不会出现一半文档在新公司、一半切片留在旧公司的惨案。
- **举个例子**：我们把 48 份知名企业手册从星辰智联搬进各自独立租户空间时，就是包在 `TransactionTemplate` 原子事务里一口气安全搬完的。
- **代码在哪**：[`V1__init_schema.sql`](../backend/src/main/resources/db/migration/V1__init_schema.sql) · [`DemoWorkspaceSeeder.java`](../backend/src/main/java/com/enterprise/knowledge/admin/DemoWorkspaceSeeder.java)

---

### 20. CORS、CNAME DNS & Cold Start（跨域门卫、域名指路牌与免费服务器午休唤醒）
- **一句话秒懂**：
  - **CORS（跨域门卫）**：后端只放行白名单里的自家网页（如 `https://knowledge.tmakerchima.cn`），陌生网站来偷数据直接拦下。
  - **CNAME DNS（域名指路牌）**：告诉全网浏览器，访问好记的 `knowledge.tmakerchima.cn` 时，请右转去 Vercel 服务器拿页面。
  - **Cold Start（免费服务器午休唤醒）**：Render 免费后端 15 分钟没人访问会先“打个盹”，有人来敲门时醒来需要 40–90 秒，所以我们在登录页加了温柔的“正在唤醒”倒计时和自动重试！
- **代码在哪**：[`SecurityConfig.java`](../backend/src/main/java/com/enterprise/knowledge/config/SecurityConfig.java) · [`coldStart.ts`](../frontend/src/utils/coldStart.ts) · [`DEPLOYMENT_VERCEL.md`](./DEPLOYMENT_VERCEL.md) · [`render.yaml`](../render.yaml)
