// 这个文件放在数据库实体文件夹里
package com.enterprise.knowledge.domain.entity;

// 引入文档权限和状态枚举、JPA 映射标签、时间点和唯一编号工具
import com.enterprise.knowledge.domain.enums.DocumentAccessLevel;
import com.enterprise.knowledge.domain.enums.DocumentStatus;
import jakarta.persistence.*;
import java.time.Instant;
import java.util.UUID;

// 标记这是一个数据库实体类
@Entity
// 绑定到 documents 表，保存用户上传到知识库的每一份文件档案
@Table(name = "documents")
public class Document {

    // 这份文档的唯一身份证号（主键）
    @Id
    private UUID id;

    // 记录这份文档属于哪家公司，不同公司的数据像独立保险箱一样隔开
    @Column(name = "workspace_id", nullable = false)
    private UUID workspaceId;

    // 是哪位用户把这份文件上传上来的
    @Column(name = "uploaded_by", nullable = false)
    private UUID uploadedBy;

    // 展示在界面上的文档标题
    @Column(nullable = false, length = 300)
    private String title;

    // 上传时的原始文件全名，比如 报销规定.pdf
    @Column(name = "file_name", nullable = false, length = 300)
    private String fileName;

    // 文件的互联网类型标签（MIME），比如 application/pdf
    @Column(name = "content_type", nullable = false, length = 150)
    private String contentType;

    // 文件后缀名，比如 pdf、docx、md
    @Column(name = "file_extension", nullable = false, length = 20)
    private String fileExtension;

    // 文件占了硬盘多少字节大小
    @Column(name = "file_size", nullable = false)
    private long fileSize;

    // 文件真正存放在服务器硬盘上的路径地址
    @Column(name = "storage_path", nullable = false, length = 500)
    private String storagePath;

    // 文件内容的 SHA-256 指纹，用来快速判断是不是重复上传了同一份文件
    @Column(name = "content_hash", nullable = false, length = 64)
    private String contentHash;

    // 保密权限等级，默认是全员都能看
    @Enumerated(EnumType.STRING)
    @Column(name = "access_level", nullable = false, length = 30)
    private DocumentAccessLevel accessLevel = DocumentAccessLevel.ALL_EMPLOYEES;

    // 文档的分类标签，默认归在 GENERAL 通用类里
    @Column(nullable = false, length = 100)
    private String category = "GENERAL";

    // 当前处理进度状态，刚上传时默认是 PENDING 等待处理
    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 30)
    private DocumentStatus status = DocumentStatus.PENDING;

    // 这份长文档一共被切成了多少个知识小碎片
    @Column(name = "chunk_count", nullable = false)
    private int chunkCount;

    // 这份文档原本一共有多少页
    @Column(name = "page_count", nullable = false)
    private int pageCount;

    // 如果解析或向量化失败了，把出错原因写在这里
    @Column(name = "error_message", columnDefinition = "TEXT")
    private String errorMessage;

    // 文档上传创建的时间
    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    // 文档信息最后一次变动的时间
    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    // 第一次入库前自动补全编号和创建/更新时间
    @PrePersist
    void prePersist() {
        // 没给编号就随机生成一个 UUID
        if (id == null) id = UUID.randomUUID();
        // 取当前时间点
        Instant now = Instant.now();
        // 没填创建时间就设为现在
        if (createdAt == null) createdAt = now;
        // 没填更新时间也设为现在
        if (updatedAt == null) updatedAt = now;
    }

    // 每次更新文档记录前自动刷新修改时间
    @PreUpdate
    void preUpdate() {
        // 把更新时间刷新到这一刻
        updatedAt = Instant.now();
    }

    // 获取文档编号
    public UUID getId() { return id; }
    // 设置文档编号
    public void setId(UUID id) { this.id = id; }
    // 获取所属公司空间编号
    public UUID getWorkspaceId() { return workspaceId; }
    // 设置所属公司空间编号
    public void setWorkspaceId(UUID workspaceId) { this.workspaceId = workspaceId; }
    // 获取上传者的用户编号
    public UUID getUploadedBy() { return uploadedBy; }
    // 设置上传者的用户编号
    public void setUploadedBy(UUID uploadedBy) { this.uploadedBy = uploadedBy; }
    // 获取文档标题
    public String getTitle() { return title; }
    // 设置文档标题
    public void setTitle(String title) { this.title = title; }
    // 获取原始文件名
    public String getFileName() { return fileName; }
    // 设置原始文件名
    public void setFileName(String fileName) { this.fileName = fileName; }
    // 获取文件 MIME 内容类型
    public String getContentType() { return contentType; }
    // 设置文件 MIME 内容类型
    public void setContentType(String contentType) { this.contentType = contentType; }
    // 获取文件后缀名
    public String getFileExtension() { return fileExtension; }
    // 设置文件后缀名
    public void setFileExtension(String fileExtension) { this.fileExtension = fileExtension; }
    // 获取文件字节大小
    public long getFileSize() { return fileSize; }
    // 设置文件字节大小
    public void setFileSize(long fileSize) { this.fileSize = fileSize; }
    // 获取磁盘存储路径
    public String getStoragePath() { return storagePath; }
    // 设置磁盘存储路径
    public void setStoragePath(String storagePath) { this.storagePath = storagePath; }
    // 获取文件内容哈希指纹
    public String getContentHash() { return contentHash; }
    // 设置文件内容哈希指纹
    public void setContentHash(String contentHash) { this.contentHash = contentHash; }
    // 获取文档访问权限等级
    public DocumentAccessLevel getAccessLevel() { return accessLevel; }
    // 设置文档访问权限等级
    public void setAccessLevel(DocumentAccessLevel accessLevel) { this.accessLevel = accessLevel; }
    // 获取文档分类标签
    public String getCategory() { return category; }
    // 设置文档分类标签
    public void setCategory(String category) { this.category = category; }
    // 获取文档处理状态
    public DocumentStatus getStatus() { return status; }
    // 设置文档处理状态
    public void setStatus(DocumentStatus status) { this.status = status; }
    // 获取切分出的片段总数
    public int getChunkCount() { return chunkCount; }
    // 设置切分出的片段总数
    public void setChunkCount(int chunkCount) { this.chunkCount = chunkCount; }
    // 获取文档总页数
    public int getPageCount() { return pageCount; }
    // 设置文档总页数
    public void setPageCount(int pageCount) { this.pageCount = pageCount; }
    // 获取处理失败的错误信息
    public String getErrorMessage() { return errorMessage; }
    // 设置处理失败的错误信息
    public void setErrorMessage(String errorMessage) { this.errorMessage = errorMessage; }
    // 获取创建时间
    public Instant getCreatedAt() { return createdAt; }
    // 设置创建时间
    public void setCreatedAt(Instant createdAt) { this.createdAt = createdAt; }
    // 获取最后更新时间
    public Instant getUpdatedAt() { return updatedAt; }
    // 设置最后更新时间
    public void setUpdatedAt(Instant updatedAt) { this.updatedAt = updatedAt; }
}
