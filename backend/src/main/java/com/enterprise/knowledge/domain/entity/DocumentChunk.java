// 这个文件放在数据库实体文件夹里
package com.enterprise.knowledge.domain.entity;

// 引入文档权限枚举、JPA 数据库映射标签、时间点和唯一编号工具
import com.enterprise.knowledge.domain.enums.DocumentAccessLevel;
import jakarta.persistence.*;
import java.time.Instant;
import java.util.UUID;

// 标记这是一个数据库实体类
@Entity
// 绑定到 document_chunks 表，把长文档切成一个个小碎片方便 AI 精准查找
@Table(name = "document_chunks")
public class DocumentChunk {

    // 这个知识小碎片的唯一编号（主键）
    @Id
    private UUID id;

    // 所属公司空间编号，不同公司的知识碎片严格分开存放
    @Column(name = "workspace_id", nullable = false)
    private UUID workspaceId;

    // 这个碎片是从哪一份原始文档里切出来的
    @Column(name = "document_id", nullable = false)
    private UUID documentId;

    // 这块碎片在整篇文档里排第几号（0、1、2...）
    @Column(name = "chunk_index", nullable = false)
    private int chunkIndex;

    // 这段内容原本在文档的第几页，默认从第 1 页算起
    @Column(name = "page_number", nullable = false)
    private int pageNumber = 1;

    // 这段内容所在的小节标题，方便引用时指路
    @Column(name = "section_title", length = 300)
    private String sectionTitle;

    // 这段内容在当前页面里排第几个段落
    @Column(name = "paragraph_index", nullable = false)
    private int paragraphIndex;

    // 这块碎片里真正的文字内容，AI 就是读它来回答问题
    @Column(nullable = false, columnDefinition = "TEXT")
    private String content;

    // 这段文字大概占了多少个 Token 长度
    @Column(name = "token_count", nullable = false)
    private int tokenCount;

    // 继承自原文档的保密等级，搜索时会按它过滤权限
    @Enumerated(EnumType.STRING)
    @Column(name = "access_level", nullable = false, length = 30)
    private DocumentAccessLevel accessLevel;

    // 继承自原文档的分类标签，比如 HR 或 FINANCE
    @Column(nullable = false, length = 100)
    private String category;

    // 把文字变成的一大串向量小数（JSON 格式），用于语义搜索
    @Column(name = "embedding_json", columnDefinition = "TEXT")
    private String embeddingJson;

    // 是用哪个向量模型把这段文字变成数字的
    @Column(name = "embedding_model", length = 120)
    private String embeddingModel;

    // 向量数组的维度长度，比如 1536 个数字
    @Column(name = "embedding_dimensions", nullable = false)
    private int embeddingDimensions;

    // 额外附加的扩展小纸条信息（JSON 格式）
    @Column(name = "metadata_json", columnDefinition = "TEXT")
    private String metadataJson;

    // 这个碎片入库创建的时间
    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    // 存库前自动补齐缺失的编号和创建时间
    @PrePersist
    void prePersist() {
        // 没给编号就随机生成一个 UUID
        if (id == null) id = UUID.randomUUID();
        // 没填创建时间就设为当前时刻
        if (createdAt == null) createdAt = Instant.now();
    }

    // 获取碎片编号
    public UUID getId() { return id; }
    // 设置碎片编号
    public void setId(UUID id) { this.id = id; }
    // 获取所属公司空间编号
    public UUID getWorkspaceId() { return workspaceId; }
    // 设置所属公司空间编号
    public void setWorkspaceId(UUID workspaceId) { this.workspaceId = workspaceId; }
    // 获取所属原文档编号
    public UUID getDocumentId() { return documentId; }
    // 设置所属原文档编号
    public void setDocumentId(UUID documentId) { this.documentId = documentId; }
    // 获取碎片顺序号
    public int getChunkIndex() { return chunkIndex; }
    // 设置碎片顺序号
    public void setChunkIndex(int chunkIndex) { this.chunkIndex = chunkIndex; }
    // 获取所在页码
    public int getPageNumber() { return pageNumber; }
    // 设置所在页码
    public void setPageNumber(int pageNumber) { this.pageNumber = pageNumber; }
    // 获取所属章节标题
    public String getSectionTitle() { return sectionTitle; }
    // 设置所属章节标题
    public void setSectionTitle(String sectionTitle) { this.sectionTitle = sectionTitle; }
    // 获取所在段落序号
    public int getParagraphIndex() { return paragraphIndex; }
    // 设置所在段落序号
    public void setParagraphIndex(int paragraphIndex) { this.paragraphIndex = paragraphIndex; }
    // 获取碎片正文内容
    public String getContent() { return content; }
    // 设置碎片正文内容
    public void setContent(String content) { this.content = content; }
    // 获取碎片 Token 长度
    public int getTokenCount() { return tokenCount; }
    // 设置碎片 Token 长度
    public void setTokenCount(int tokenCount) { this.tokenCount = tokenCount; }
    // 获取保密权限等级
    public DocumentAccessLevel getAccessLevel() { return accessLevel; }
    // 设置保密权限等级
    public void setAccessLevel(DocumentAccessLevel accessLevel) { this.accessLevel = accessLevel; }
    // 获取文档分类标签
    public String getCategory() { return category; }
    // 设置文档分类标签
    public void setCategory(String category) { this.category = category; }
    // 获取向量数组 JSON 字符串
    public String getEmbeddingJson() { return embeddingJson; }
    // 设置向量数组 JSON 字符串
    public void setEmbeddingJson(String embeddingJson) { this.embeddingJson = embeddingJson; }
    // 获取生成向量的模型名称
    public String getEmbeddingModel() { return embeddingModel; }
    // 设置生成向量的模型名称
    public void setEmbeddingModel(String embeddingModel) { this.embeddingModel = embeddingModel; }
    // 获取向量维度数
    public int getEmbeddingDimensions() { return embeddingDimensions; }
    // 设置向量维度数
    public void setEmbeddingDimensions(int embeddingDimensions) { this.embeddingDimensions = embeddingDimensions; }
    // 获取扩展元数据 JSON
    public String getMetadataJson() { return metadataJson; }
    // 设置扩展元数据 JSON
    public void setMetadataJson(String metadataJson) { this.metadataJson = metadataJson; }
    // 获取创建时间
    public Instant getCreatedAt() { return createdAt; }
    // 设置创建时间
    public void setCreatedAt(Instant createdAt) { this.createdAt = createdAt; }
}
