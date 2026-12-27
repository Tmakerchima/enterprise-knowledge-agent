package com.enterprise.knowledge.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

import java.math.BigDecimal;
import java.util.Arrays;
import java.util.List;

@ConfigurationProperties(prefix = "app")
public class AppProperties {

    private Jwt jwt = new Jwt();
    private Cors cors = new Cors();
    private Storage storage = new Storage();
    private VectorStore vectorStore = new VectorStore();
    private Ai ai = new Ai();
    private Rag rag = new Rag();
    private Agent agent = new Agent();
    private Demo demo = new Demo();

    public Jwt getJwt() {
        return jwt;
    }

    public void setJwt(Jwt jwt) {
        this.jwt = jwt;
    }

    public Cors getCors() {
        return cors;
    }

    public void setCors(Cors cors) {
        this.cors = cors;
    }

    public Storage getStorage() {
        return storage;
    }

    public void setStorage(Storage storage) {
        this.storage = storage;
    }

    public VectorStore getVectorStore() {
        return vectorStore;
    }

    public void setVectorStore(VectorStore vectorStore) {
        this.vectorStore = vectorStore;
    }

    public Ai getAi() {
        return ai;
    }

    public void setAi(Ai ai) {
        this.ai = ai;
    }

    public Rag getRag() {
        return rag;
    }

    public void setRag(Rag rag) {
        this.rag = rag;
    }

    public Agent getAgent() {
        return agent;
    }

    public void setAgent(Agent agent) {
        this.agent = agent;
    }

    public Demo getDemo() {
        return demo;
    }

    public void setDemo(Demo demo) {
        this.demo = demo;
    }

    public static class Jwt {
        private String secret;
        private long expirationMs = 86400000L;

        public String getSecret() {
            return secret;
        }

        public void setSecret(String secret) {
            this.secret = secret;
        }

        public long getExpirationMs() {
            return expirationMs;
        }

        public void setExpirationMs(long expirationMs) {
            this.expirationMs = expirationMs;
        }
    }

    public static class Cors {
        private String allowedOrigins = "http://localhost:5173,https://knowledge.tmakerchima.cn";

        public String getAllowedOrigins() {
            return allowedOrigins;
        }

        public void setAllowedOrigins(String allowedOrigins) {
            this.allowedOrigins = allowedOrigins;
        }

        public List<String> getAllowedOriginList() {
            return Arrays.stream(allowedOrigins.split(","))
                    .map(String::trim)
                    .filter(s -> !s.isEmpty())
                    .toList();
        }
    }

    public static class Storage {
        private String uploadDir = "./uploads";

        public String getUploadDir() {
            return uploadDir;
        }

        public void setUploadDir(String uploadDir) {
            this.uploadDir = uploadDir;
        }
    }

    public static class VectorStore {
        private String mode = "auto";
        private int dimensions = 1536;

        public String getMode() {
            return mode;
        }

        public void setMode(String mode) {
            this.mode = mode;
        }

        public int getDimensions() {
            return dimensions;
        }

        public void setDimensions(int dimensions) {
            this.dimensions = dimensions;
        }
    }

    public static class Ai {
        private String provider = "openai";
        private String embeddingProvider = "auto";
        private String baseUrl = "https://api.openai.com/v1";
        private String apiKey = "";
        private String chatModel = "gpt-4o-mini";
        private String embeddingModel = "text-embedding-3-small";
        private int timeoutSeconds = 45;
        private int maxRetries = 3;
        private long retryBackoffMs = 500;
        private BigDecimal promptCostPer1k = new BigDecimal("0.00015");
        private BigDecimal completionCostPer1k = new BigDecimal("0.00060");
        private BigDecimal embeddingCostPer1k = new BigDecimal("0.00002");

        public String getProvider() {
            return provider;
        }

        public void setProvider(String provider) {
            this.provider = provider;
        }

        public String getEmbeddingProvider() {
            return embeddingProvider;
        }

        public void setEmbeddingProvider(String embeddingProvider) {
            this.embeddingProvider = embeddingProvider;
        }

        public String getBaseUrl() {
            return baseUrl;
        }

        public void setBaseUrl(String baseUrl) {
            this.baseUrl = baseUrl;
        }

        public String getApiKey() {
            return apiKey;
        }

        public void setApiKey(String apiKey) {
            this.apiKey = apiKey;
        }

        public String getChatModel() {
            return chatModel;
        }

        public void setChatModel(String chatModel) {
            this.chatModel = chatModel;
        }

        public String getEmbeddingModel() {
            return embeddingModel;
        }

        public void setEmbeddingModel(String embeddingModel) {
            this.embeddingModel = embeddingModel;
        }

        public int getTimeoutSeconds() {
            return timeoutSeconds;
        }

        public void setTimeoutSeconds(int timeoutSeconds) {
            this.timeoutSeconds = timeoutSeconds;
        }

        public int getMaxRetries() {
            return maxRetries;
        }

        public void setMaxRetries(int maxRetries) {
            this.maxRetries = maxRetries;
        }

        public long getRetryBackoffMs() {
            return retryBackoffMs;
        }

        public void setRetryBackoffMs(long retryBackoffMs) {
            this.retryBackoffMs = retryBackoffMs;
        }

        public BigDecimal getPromptCostPer1k() {
            return promptCostPer1k;
        }

        public void setPromptCostPer1k(BigDecimal promptCostPer1k) {
            this.promptCostPer1k = promptCostPer1k;
        }

        public BigDecimal getCompletionCostPer1k() {
            return completionCostPer1k;
        }

        public void setCompletionCostPer1k(BigDecimal completionCostPer1k) {
            this.completionCostPer1k = completionCostPer1k;
        }

        public BigDecimal getEmbeddingCostPer1k() {
            return embeddingCostPer1k;
        }

        public void setEmbeddingCostPer1k(BigDecimal embeddingCostPer1k) {
            this.embeddingCostPer1k = embeddingCostPer1k;
        }
    }

    public static class Rag {
        private int chunkSize = 650;
        private int chunkOverlap = 120;
        private int defaultTopK = 5;
        private double minConfidenceScore = 0.22;
        private int rrfK = 60;

        public int getChunkSize() {
            return chunkSize;
        }

        public void setChunkSize(int chunkSize) {
            this.chunkSize = chunkSize;
        }

        public int getChunkOverlap() {
            return chunkOverlap;
        }

        public void setChunkOverlap(int chunkOverlap) {
            this.chunkOverlap = chunkOverlap;
        }

        public int getDefaultTopK() {
            return defaultTopK;
        }

        public void setDefaultTopK(int defaultTopK) {
            this.defaultTopK = defaultTopK;
        }

        public double getMinConfidenceScore() {
            return minConfidenceScore;
        }

        public void setMinConfidenceScore(double minConfidenceScore) {
            this.minConfidenceScore = minConfidenceScore;
        }

        public int getRrfK() {
            return rrfK;
        }

        public void setRrfK(int rrfK) {
            this.rrfK = rrfK;
        }
    }

    public static class Agent {
        private int toolTimeoutSeconds = 20;
        private int toolMaxRetries = 2;
        private int maxHistoryMessages = 10;

        public int getToolTimeoutSeconds() {
            return toolTimeoutSeconds;
        }

        public void setToolTimeoutSeconds(int toolTimeoutSeconds) {
            this.toolTimeoutSeconds = toolTimeoutSeconds;
        }

        public int getToolMaxRetries() {
            return toolMaxRetries;
        }

        public void setToolMaxRetries(int toolMaxRetries) {
            this.toolMaxRetries = toolMaxRetries;
        }

        public int getMaxHistoryMessages() {
            return maxHistoryMessages;
        }

        public void setMaxHistoryMessages(int maxHistoryMessages) {
            this.maxHistoryMessages = maxHistoryMessages;
        }
    }

    public static class Demo {
        private boolean seedEnabled = false;
        private boolean autofillEnabled = true;
        private String docsDir = "../demo-docs";
        private String workspaceName = "星辰智联科技有限公司 (Demo Workspace)";
        private String globalAdminEmail = "global-admin@knowledge.demo";
        private String globalAdminPassword = "";
        private String adminEmail = "admin@starlink-demo.local";
        private String adminPassword = "";
        private String financeEmail = "finance@starlink-demo.local";
        private String financePassword = "";
        private String memberEmail = "member@starlink-demo.local";
        private String memberPassword = "";

        public boolean isAutofillEnabled() {
            return autofillEnabled;
        }

        public void setAutofillEnabled(boolean autofillEnabled) {
            this.autofillEnabled = autofillEnabled;
        }

        public String getGlobalAdminEmail() {
            return globalAdminEmail;
        }

        public void setGlobalAdminEmail(String globalAdminEmail) {
            this.globalAdminEmail = globalAdminEmail;
        }

        public String getGlobalAdminPassword() {
            return globalAdminPassword;
        }

        public void setGlobalAdminPassword(String globalAdminPassword) {
            this.globalAdminPassword = globalAdminPassword;
        }

        public boolean isSeedEnabled() {
            return seedEnabled;
        }

        public void setSeedEnabled(boolean seedEnabled) {
            this.seedEnabled = seedEnabled;
        }

        public String getDocsDir() {
            return docsDir;
        }

        public void setDocsDir(String docsDir) {
            this.docsDir = docsDir;
        }

        public String getWorkspaceName() {
            return workspaceName;
        }

        public void setWorkspaceName(String workspaceName) {
            this.workspaceName = workspaceName;
        }

        public String getAdminEmail() {
            return adminEmail;
        }

        public void setAdminEmail(String adminEmail) {
            this.adminEmail = adminEmail;
        }

        public String getAdminPassword() {
            return adminPassword;
        }

        public void setAdminPassword(String adminPassword) {
            this.adminPassword = adminPassword;
        }

        public String getFinanceEmail() {
            return financeEmail;
        }

        public void setFinanceEmail(String financeEmail) {
            this.financeEmail = financeEmail;
        }

        public String getFinancePassword() {
            return financePassword;
        }

        public void setFinancePassword(String financePassword) {
            this.financePassword = financePassword;
        }

        public String getMemberEmail() {
            return memberEmail;
        }

        public void setMemberEmail(String memberEmail) {
            this.memberEmail = memberEmail;
        }

        public String getMemberPassword() {
            return memberPassword;
        }

        public void setMemberPassword(String memberPassword) {
            this.memberPassword = memberPassword;
        }
    }
}
