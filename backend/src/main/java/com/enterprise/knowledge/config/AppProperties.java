// 声明这个文件属于系统配置模块
package com.enterprise.knowledge.config;

// 引入 Spring 配置绑定注解、高精度小数和集合工具
import org.springframework.boot.context.properties.ConfigurationProperties;

import java.math.BigDecimal;
import java.util.Arrays;
import java.util.List;

// 整套系统的总控制面板：自动把配置文件里 app.* 开头的参数装进这里
@ConfigurationProperties(prefix = "app")
public class AppProperties {

    // JWT 通行证相关开关和参数
    private Jwt jwt = new Jwt();
    // 跨域白名单设置
    private Cors cors = new Cors();
    // 文件上传保存路径设置
    private Storage storage = new Storage();
    // 向量记忆库设置
    private VectorStore vectorStore = new VectorStore();
    // AI 大模型连接和计费参数
    private Ai ai = new Ai();
    // 知识库检索（RAG）切片和打分参数
    private Rag rag = new Rag();
    // 智能体工具超时和对话记忆条数参数
    private Agent agent = new Agent();
    // 一键演示环境的种子账号和示例文档配置
    private Demo demo = new Demo();

    // 获取 JWT 配置盒
    public Jwt getJwt() {
        // 返回 jwt 配置对象
        return jwt;
    }

    // 修改 JWT 配置盒
    public void setJwt(Jwt jwt) {
        // 保存新的 jwt 配置
        this.jwt = jwt;
    }

    // 获取跨域配置盒
    public Cors getCors() {
        // 返回 cors 配置对象
        return cors;
    }

    // 修改跨域配置盒
    public void setCors(Cors cors) {
        // 保存新的 cors 配置
        this.cors = cors;
    }

    // 获取文件存储配置盒
    public Storage getStorage() {
        // 返回 storage 配置对象
        return storage;
    }

    // 修改文件存储配置盒
    public void setStorage(Storage storage) {
        // 保存新的 storage 配置
        this.storage = storage;
    }

    // 获取向量库配置盒
    public VectorStore getVectorStore() {
        // 返回 vectorStore 配置对象
        return vectorStore;
    }

    // 修改向量库配置盒
    public void setVectorStore(VectorStore vectorStore) {
        // 保存新的 vectorStore 配置
        this.vectorStore = vectorStore;
    }

    // 获取 AI 模型配置盒
    public Ai getAi() {
        // 返回 ai 配置对象
        return ai;
    }

    // 修改 AI 模型配置盒
    public void setAi(Ai ai) {
        // 保存新的 ai 配置
        this.ai = ai;
    }

    // 获取 RAG 检索配置盒
    public Rag getRag() {
        // 返回 rag 配置对象
        return rag;
    }

    // 修改 RAG 检索配置盒
    public void setRag(Rag rag) {
        // 保存新的 rag 配置
        this.rag = rag;
    }

    // 获取智能体配置盒
    public Agent getAgent() {
        // 返回 agent 配置对象
        return agent;
    }

    // 修改智能体配置盒
    public void setAgent(Agent agent) {
        // 保存新的 agent 配置
        this.agent = agent;
    }

    // 获取演示模式配置盒
    public Demo getDemo() {
        // 返回 demo 配置对象
        return demo;
    }

    // 修改演示模式配置盒
    public void setDemo(Demo demo) {
        // 保存新的 demo 配置
        this.demo = demo;
    }

    // 电子通行证（JWT）的小配置盒
    public static class Jwt {
        // 给通行证盖防伪章的秘密口令
        private String secret;
        // 通行证默认有效 24 小时（86400000 毫秒）
        private long expirationMs = 86400000L;

        // 读取秘密口令
        public String getSecret() {
            // 返回密钥文字
            return secret;
        }

        // 设置秘密口令
        public void setSecret(String secret) {
            // 保存密钥文字
            this.secret = secret;
        }

        // 读取通行证有效时长（毫秒）
        public long getExpirationMs() {
            // 返回过期毫秒数
            return expirationMs;
        }

        // 设置通行证有效时长（毫秒）
        public void setExpirationMs(long expirationMs) {
            // 保存过期毫秒数
            this.expirationMs = expirationMs;
        }
    }

    // 跨域白名单（CORS）的小配置盒
    public static class Cors {
        // 允许访问后端的前端网址，用逗号隔开
        private String allowedOrigins = "http://localhost:5173,https://knowledge.tmakerchima.cn";

        // 读取原始的逗号分隔网址字符串
        public String getAllowedOrigins() {
            // 返回原始白名单文本
            return allowedOrigins;
        }

        // 设置允许访问的前端网址字符串
        public void setAllowedOrigins(String allowedOrigins) {
            // 保存白名单文本
            this.allowedOrigins = allowedOrigins;
        }

        // 把逗号串起来的网址拆成干干净净的列表
        public List<String> getAllowedOriginList() {
            // 按逗号切开、去掉每个网址首尾空格、扔掉空项，再打包成列表
            return Arrays.stream(allowedOrigins.split(","))
                    // 清理每个网址前后的多余空白
                    .map(String::trim)
                    // 过滤掉不小心多写逗号产生的空字符串
                    .filter(s -> !s.isEmpty())
                    // 收集成不可变列表返回
                    .toList();
        }
    }

    // 本地硬盘文件存储的小配置盒
    public static class Storage {
        // 上传文件默认存放的文件夹位置
        private String uploadDir = "./uploads";

        // 读取上传文件夹路径
        public String getUploadDir() {
            // 返回目录路径
            return uploadDir;
        }

        // 设置上传文件夹路径
        public void setUploadDir(String uploadDir) {
            // 保存目录路径
            this.uploadDir = uploadDir;
        }
    }

    // 向量数据库的小配置盒（用来按意思找相似文章）
    public static class VectorStore {
        // 向量模式：auto 表示自动判断是否启用 pgvector
        private String mode = "auto";
        // 每段文字翻译成数字向量的维度长度，默认 1536 维
        private int dimensions = 1536;

        // 读取向量存储模式
        public String getMode() {
            // 返回当前模式
            return mode;
        }

        // 设置向量存储模式
        public void setMode(String mode) {
            // 保存模式设置
            this.mode = mode;
        }

        // 读取向量维度大小
        public int getDimensions() {
            // 返回向量维数
            return dimensions;
        }

        // 设置向量维度大小
        public void setDimensions(int dimensions) {
            // 保存向量维数
            this.dimensions = dimensions;
        }
    }

    // AI 大脑连接和花钱统计的小配置盒
    public static class Ai {
        // 聊天模型供应商（如 openai、mock 等）
        private String provider = "openai";
        // 文本向量化供应商，auto 表示跟着主供应商走
        private String embeddingProvider = "auto";
        // 调用 AI 接口的服务器基础网址
        private String baseUrl = "https://api.openai.com/v1";
        // 调用 AI 接口的钥匙（API Key）
        private String apiKey = "";
        // 默认用来聊天的 AI 模型名字
        private String chatModel = "gpt-4o-mini";
        // 默认用来把文字变数字向量的模型名字
        private String embeddingModel = "text-embedding-3-small";
        // 等 AI 回复的最长耐心时间（秒）
        private int timeoutSeconds = 45;
        // 调用 AI 失败后最多重试几次
        private int maxRetries = 3;
        // 每次重试前先歇多少毫秒
        private long retryBackoffMs = 500;
        // 估算提问每 1000 个 token 花多少钱（美元）
        private BigDecimal promptCostPer1k = new BigDecimal("0.00015");
        // 估算 AI 回答每 1000 个 token 花多少钱（美元）
        private BigDecimal completionCostPer1k = new BigDecimal("0.00060");
        // 估算文字转向量每 1000 个 token 花多少钱（美元）
        private BigDecimal embeddingCostPer1k = new BigDecimal("0.00002");

        // 读取 AI 供应商名称
        public String getProvider() {
            // 返回供应商名
            return provider;
        }

        // 设置 AI 供应商名称
        public void setProvider(String provider) {
            // 保存供应商名
            this.provider = provider;
        }

        // 读取向量化供应商名称
        public String getEmbeddingProvider() {
            // 返回向量供应商名
            return embeddingProvider;
        }

        // 设置向量化供应商名称
        public void setEmbeddingProvider(String embeddingProvider) {
            // 保存向量供应商名
            this.embeddingProvider = embeddingProvider;
        }

        // 读取 AI 接口基础网址
        public String getBaseUrl() {
            // 返回基础网址
            return baseUrl;
        }

        // 设置 AI 接口基础网址
        public void setBaseUrl(String baseUrl) {
            // 保存基础网址
            this.baseUrl = baseUrl;
        }

        // 读取 AI 访问钥匙
        public String getApiKey() {
            // 返回 API Key
            return apiKey;
        }

        // 设置 AI 访问钥匙
        public void setApiKey(String apiKey) {
            // 保存 API Key
            this.apiKey = apiKey;
        }

        // 读取聊天模型名称
        public String getChatModel() {
            // 返回聊天模型名
            return chatModel;
        }

        // 设置聊天模型名称
        public void setChatModel(String chatModel) {
            // 保存聊天模型名
            this.chatModel = chatModel;
        }

        // 读取向量化模型名称
        public String getEmbeddingModel() {
            // 返回向量模型名
            return embeddingModel;
        }

        // 设置向量化模型名称
        public void setEmbeddingModel(String embeddingModel) {
            // 保存向量模型名
            this.embeddingModel = embeddingModel;
        }

        // 读取请求超时秒数
        public int getTimeoutSeconds() {
            // 返回超时秒数
            return timeoutSeconds;
        }

        // 设置请求超时秒数
        public void setTimeoutSeconds(int timeoutSeconds) {
            // 保存超时秒数
            this.timeoutSeconds = timeoutSeconds;
        }

        // 读取最大重试次数
        public int getMaxRetries() {
            // 返回重试次数
            return maxRetries;
        }

        // 设置最大重试次数
        public void setMaxRetries(int maxRetries) {
            // 保存重试次数
            this.maxRetries = maxRetries;
        }

        // 读取重试等待间隔（毫秒）
        public long getRetryBackoffMs() {
            // 返回退避毫秒数
            return retryBackoffMs;
        }

        // 设置重试等待间隔（毫秒）
        public void setRetryBackoffMs(long retryBackoffMs) {
            // 保存退避毫秒数
            this.retryBackoffMs = retryBackoffMs;
        }

        // 读取提问部分每千 token 单价
        public BigDecimal getPromptCostPer1k() {
            // 返回提问单价
            return promptCostPer1k;
        }

        // 设置提问部分每千 token 单价
        public void setPromptCostPer1k(BigDecimal promptCostPer1k) {
            // 保存提问单价
            this.promptCostPer1k = promptCostPer1k;
        }

        // 读取回答部分每千 token 单价
        public BigDecimal getCompletionCostPer1k() {
            // 返回回答单价
            return completionCostPer1k;
        }

        // 设置回答部分每千 token 单价
        public void setCompletionCostPer1k(BigDecimal completionCostPer1k) {
            // 保存回答单价
            this.completionCostPer1k = completionCostPer1k;
        }

        // 读取向量化每千 token 单价
        public BigDecimal getEmbeddingCostPer1k() {
            // 返回向量化单价
            return embeddingCostPer1k;
        }

        // 设置向量化每千 token 单价
        public void setEmbeddingCostPer1k(BigDecimal embeddingCostPer1k) {
            // 保存向量化单价
            this.embeddingCostPer1k = embeddingCostPer1k;
        }
    }

    // 知识库检索（RAG）切块和打分规则的小配置盒
    public static class Rag {
        // 每块文档切片默认大约 650 个字符
        private int chunkSize = 650;
        // 相邻两块切片之间重叠 120 个字符，防止把一句话拦腰切断
        private int chunkOverlap = 120;
        // 每次搜索默认挑选最相关的前 5 块知识
        private int defaultTopK = 5;
        // 最低及格置信度分数，低于这个分数的资料就不太靠谱
        private double minConfidenceScore = 0.22;
        // 混合搜索排名融合（RRF）公式里的平滑常数，默认 60
        private int rrfK = 60;

        // 读取单块切片长度
        public int getChunkSize() {
            // 返回切片字符数
            return chunkSize;
        }

        // 设置单块切片长度
        public void setChunkSize(int chunkSize) {
            // 保存切片字符数
            this.chunkSize = chunkSize;
        }

        // 读取切片重叠长度
        public int getChunkOverlap() {
            // 返回重叠字符数
            return chunkOverlap;
        }

        // 设置切片重叠长度
        public void setChunkOverlap(int chunkOverlap) {
            // 保存重叠字符数
            this.chunkOverlap = chunkOverlap;
        }

        // 读取默认召回条数
        public int getDefaultTopK() {
            // 返回默认条数
            return defaultTopK;
        }

        // 设置默认召回条数
        public void setDefaultTopK(int defaultTopK) {
            // 保存默认条数
            this.defaultTopK = defaultTopK;
        }

        // 读取最低信心分数门槛
        public double getMinConfidenceScore() {
            // 返回最低信心分数
            return minConfidenceScore;
        }

        // 设置最低信心分数门槛
        public void setMinConfidenceScore(double minConfidenceScore) {
            // 保存最低信心分数
            this.minConfidenceScore = minConfidenceScore;
        }

        // 读取 RRF 融合常数 K
        public int getRrfK() {
            // 返回 RRF 常数
            return rrfK;
        }

        // 设置 RRF 融合常数 K
        public void setRrfK(int rrfK) {
            // 保存 RRF 常数
            this.rrfK = rrfK;
        }
    }

    // AI 智能体干活规矩的小配置盒
    public static class Agent {
        // 单个工具执行最多等多久（秒）
        private int toolTimeoutSeconds = 20;
        // 工具出错后最多自动重试几次
        private int toolMaxRetries = 2;
        // 聊天时最多回看最近多少条历史消息
        private int maxHistoryMessages = 10;

        // 读取工具超时时间
        public int getToolTimeoutSeconds() {
            // 返回超时秒数
            return toolTimeoutSeconds;
        }

        // 设置工具超时时间
        public void setToolTimeoutSeconds(int toolTimeoutSeconds) {
            // 保存超时秒数
            this.toolTimeoutSeconds = toolTimeoutSeconds;
        }

        // 读取工具最大重试次数
        public int getToolMaxRetries() {
            // 返回重试次数
            return toolMaxRetries;
        }

        // 设置工具最大重试次数
        public void setToolMaxRetries(int toolMaxRetries) {
            // 保存重试次数
            this.toolMaxRetries = toolMaxRetries;
        }

        // 读取历史对话记忆条数上限
        public int getMaxHistoryMessages() {
            // 返回最大历史条数
            return maxHistoryMessages;
        }

        // 设置历史对话记忆条数上限
        public void setMaxHistoryMessages(int maxHistoryMessages) {
            // 保存最大历史条数
            this.maxHistoryMessages = maxHistoryMessages;
        }
    }

    // 演示环境（一键体验样板间）的小配置盒
    public static class Demo {
        // 启动时是否自动往数据库种演示数据，默认关闭
        private boolean seedEnabled = false;
        // 登录页是否显示“一键填入体验账号”按钮，默认开启
        private boolean autofillEnabled = true;
        // 演示用示例文档存放的文件夹路径
        private String docsDir = "../demo-docs";
        // 演示公司的名字
        private String workspaceName = "星辰智联科技有限公司 (Demo Workspace)";
        // 演示用全站超级管理员的邮箱
        private String globalAdminEmail = "global-admin@knowledge.demo";
        // 演示用全站超级管理员的密码
        private String globalAdminPassword = "";
        // 演示用公司管理员的邮箱
        private String adminEmail = "admin@starlink-demo.local";
        // 演示用公司管理员的密码
        private String adminPassword = "";
        // 演示用财务部员工的邮箱
        private String financeEmail = "finance@starlink-demo.local";
        // 演示用财务部员工的密码
        private String financePassword = "";
        // 演示用普通员工的邮箱
        private String memberEmail = "member@starlink-demo.local";
        // 演示用普通员工的密码
        private String memberPassword = "";

        // 读取是否允许登录页自动填演示密码
        public boolean isAutofillEnabled() {
            // 返回自动填充开关状态
            return autofillEnabled;
        }

        // 设置是否允许登录页自动填演示密码
        public void setAutofillEnabled(boolean autofillEnabled) {
            // 保存自动填充开关
            this.autofillEnabled = autofillEnabled;
        }

        // 读取演示超管邮箱
        public String getGlobalAdminEmail() {
            // 返回超管邮箱
            return globalAdminEmail;
        }

        // 设置演示超管邮箱
        public void setGlobalAdminEmail(String globalAdminEmail) {
            // 保存超管邮箱
            this.globalAdminEmail = globalAdminEmail;
        }

        // 读取演示超管密码
        public String getGlobalAdminPassword() {
            // 返回超管密码
            return globalAdminPassword;
        }

        // 设置演示超管密码
        public void setGlobalAdminPassword(String globalAdminPassword) {
            // 保存超管密码
            this.globalAdminPassword = globalAdminPassword;
        }

        // 读取是否开启演示数据自动初始化
        public boolean isSeedEnabled() {
            // 返回播种开关状态
            return seedEnabled;
        }

        // 设置是否开启演示数据自动初始化
        public void setSeedEnabled(boolean seedEnabled) {
            // 保存播种开关
            this.seedEnabled = seedEnabled;
        }

        // 读取演示文档所在目录
        public String getDocsDir() {
            // 返回文档目录路径
            return docsDir;
        }

        // 设置演示文档所在目录
        public void setDocsDir(String docsDir) {
            // 保存文档目录路径
            this.docsDir = docsDir;
        }

        // 读取演示公司名称
        public String getWorkspaceName() {
            // 返回公司名字
            return workspaceName;
        }

        // 设置演示公司名称
        public void setWorkspaceName(String workspaceName) {
            // 保存公司名字
            this.workspaceName = workspaceName;
        }

        // 读取演示管理员邮箱
        public String getAdminEmail() {
            // 返回管理员邮箱
            return adminEmail;
        }

        // 设置演示管理员邮箱
        public void setAdminEmail(String adminEmail) {
            // 保存管理员邮箱
            this.adminEmail = adminEmail;
        }

        // 读取演示管理员密码
        public String getAdminPassword() {
            // 返回管理员密码
            return adminPassword;
        }

        // 设置演示管理员密码
        public void setAdminPassword(String adminPassword) {
            // 保存管理员密码
            this.adminPassword = adminPassword;
        }

        // 读取演示财务账号邮箱
        public String getFinanceEmail() {
            // 返回财务邮箱
            return financeEmail;
        }

        // 设置演示财务账号邮箱
        public void setFinanceEmail(String financeEmail) {
            // 保存财务邮箱
            this.financeEmail = financeEmail;
        }

        // 读取演示财务账号密码
        public String getFinancePassword() {
            // 返回财务密码
            return financePassword;
        }

        // 设置演示财务账号密码
        public void setFinancePassword(String financePassword) {
            // 保存财务密码
            this.financePassword = financePassword;
        }

        // 读取演示普通员工邮箱
        public String getMemberEmail() {
            // 返回普通员工邮箱
            return memberEmail;
        }

        // 设置演示普通员工邮箱
        public void setMemberEmail(String memberEmail) {
            // 保存普通员工邮箱
            this.memberEmail = memberEmail;
        }

        // 读取演示普通员工密码
        public String getMemberPassword() {
            // 返回普通员工密码
            return memberPassword;
        }

        // 设置演示普通员工密码
        public void setMemberPassword(String memberPassword) {
            // 保存普通员工密码
            this.memberPassword = memberPassword;
        }
    }
}
