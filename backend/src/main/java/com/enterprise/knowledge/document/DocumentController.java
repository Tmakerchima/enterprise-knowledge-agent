// 声明这个文件属于文档上传与管理模块
package com.enterprise.knowledge.document;

// 引入防重提交服务、文档数据盒、枚举、权限保安和 Spring 文件上传注解
import com.enterprise.knowledge.agent.IdempotencyService;
import com.enterprise.knowledge.document.dto.DocumentDtos.*;
import com.enterprise.knowledge.domain.enums.DocumentAccessLevel;
import com.enterprise.knowledge.domain.enums.DocumentStatus;
import com.enterprise.knowledge.security.AccessControlService;
import com.enterprise.knowledge.security.UserPrincipal;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

import java.util.List;
import java.util.UUID;

// 图书馆借阅与藏书前台窗口：负责接待上传文档、查书架、翻页看切片、重试和删书
@RestController
@RequestMapping("/api/v1/documents")
public class DocumentController {

    // 真正负责管理文档增删改查的图书管理员
    private final DocumentService documentService;
    // 负责验明访客身份的保安大叔
    private final AccessControlService accessControl;
    // 防手抖重复提交检查员（记住最近的上传单号，防止网速慢点两下传两遍）
    private final IdempotencyService idempotencyService;

    // 构造方法：把图书管理员、保安和防重检查员请到前台
    public DocumentController(DocumentService documentService,
                              AccessControlService accessControl,
                              IdempotencyService idempotencyService) {
        // 保存文档业务服务
        this.documentService = documentService;
        // 保存权限检查服务
        this.accessControl = accessControl;
        // 保存幂等防重服务
        this.idempotencyService = idempotencyService;
    }

    // 上传新文档到知识库的接口（POST /api/v1/documents/upload，支持表单文件上传）
    @PostMapping(value = "/upload", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ResponseEntity<DocumentResponse> upload(
            // 用户上传的实体文件（PDF/DOCX/TXT/MD）
            @RequestPart("file") MultipartFile file,
            // 可选的文档自定义标题
            @RequestParam(value = "title", required = false) String title,
            // 可选的保密等级，不填默认全员可见
            @RequestParam(value = "accessLevel", required = false, defaultValue = "ALL_EMPLOYEES") DocumentAccessLevel accessLevel,
            // 可选的分类标签，不填默认通用类
            @RequestParam(value = "category", required = false, defaultValue = "GENERAL") String category,
            // 可选的目标公司编号（只有超级管理员可以传别家公司）
            @RequestParam(value = "targetWorkspaceId", required = false) UUID targetWorkspaceId,
            // 可选的防重复提交钥匙（Idempotency-Key）
            @RequestHeader(value = "Idempotency-Key", required = false) String idempotencyKey
    ) {
        // 先确认用户已经登录，拿到身份卡
        UserPrincipal principal = accessControl.requireCurrentUser();
        // 把文件名、大小、标题、权限、分类和目标公司拼成一条上传特征指纹
        String fingerprint = (file.getOriginalFilename() == null ? "" : file.getOriginalFilename())
                + "|" + file.getSize() + "|" + (title == null ? "" : title)
                + "|" + accessLevel + "|" + category
                + "|" + (targetWorkspaceId == null ? "" : targetWorkspaceId);

        // 先查查这个防重单号刚才是不是已经处理过了，避免手抖重复上传
        var replay = idempotencyService.findReplay(
                principal.workspaceId(), principal.userId(), idempotencyKey,
                "POST:/api/v1/documents/upload", fingerprint, DocumentResponse.class);
        // 如果刚才已经成功处理过一模一样的单号，直接把上次结果原样回放
        if (replay.isPresent()) {
            // 返回缓存好的上次状态码和响应内容
            return ResponseEntity.status(replay.get().statusCode()).body(replay.get().body());
        }

        // 正式把文件存盘并排进后台异步解析队列
        DocumentResponse response = documentService.upload(principal, file, title, accessLevel, category, targetWorkspaceId, false);
        // 如果是重复文件直接命中去重就回 200 OK，新上传排队解析就回 202 Accepted
        int statusCode = response.deduplicated() ? HttpStatus.OK.value() : HttpStatus.ACCEPTED.value();
        // 把这次上传结果登记进防重小本本，防止短时间重试造成重复
        idempotencyService.saveRecord(
                principal.workspaceId(), principal.userId(), idempotencyKey,
                "POST:/api/v1/documents/upload", fingerprint, statusCode, response);
        // 把最终文档卡片返回给前端
        return ResponseEntity.status(statusCode).body(response);
    }

    // 列出书架上当前用户有权查看的文档列表（支持按状态、分类、权限、关键字和公司筛选）
    @GetMapping
    public ResponseEntity<List<DocumentResponse>> list(
            // 可选：按处理状态筛选（如 READY、FAILED）
            @RequestParam(value = "status", required = false) DocumentStatus status,
            // 可选：按分类筛选（如 HR、FINANCE）
            @RequestParam(value = "category", required = false) String category,
            // 可选：按保密等级筛选
            @RequestParam(value = "accessLevel", required = false) DocumentAccessLevel accessLevel,
            // 可选：按标题或文件名模糊搜索
            @RequestParam(value = "q", required = false) String q,
            // 可选：指定查询哪家公司（非超管只能查自家）
            @RequestParam(value = "workspaceId", required = false) UUID workspaceId
    ) {
        // 先验证登录拿身份卡
        UserPrincipal principal = accessControl.requireCurrentUser();
        // 返回按权限和条件过滤好的文档清单
        return ResponseEntity.ok(documentService.listDocuments(principal, status, category, accessLevel, q, workspaceId));
    }

    // 查看某一份具体文档的详细信息（GET /api/v1/documents/{id}）
    @GetMapping("/{id}")
    public ResponseEntity<DocumentResponse> get(@PathVariable UUID id) {
        // 先验证登录拿身份卡
        UserPrincipal principal = accessControl.requireCurrentUser();
        // 返回这份文档的详细卡片
        return ResponseEntity.ok(documentService.getDocument(principal, id));
    }

    // 查看某份文档被切出来的知识碎片列表（GET /api/v1/documents/{id}/chunks）
    @GetMapping("/{id}/chunks")
    public ResponseEntity<List<DocumentChunkResponse>> getChunks(
            // 目标文档编号
            @PathVariable UUID id,
            // 可选：最多返回多少块切片
            @RequestParam(value = "limit", required = false) Integer limit,
            // 可选：跳过前面多少块（用于分页翻页）
            @RequestParam(value = "offset", required = false) Integer offset
    ) {
        // 先验证登录拿身份卡
        UserPrincipal principal = accessControl.requireCurrentUser();
        // 返回分页切好的知识片段列表
        return ResponseEntity.ok(documentService.getDocumentChunks(principal, id, limit, offset));
    }

    // 如果某份文档解析失败了，点一下重新排队解析（POST /api/v1/documents/{id}/retry）
    @PostMapping("/{id}/retry")
    public ResponseEntity<DocumentResponse> retry(@PathVariable UUID id) {
        // 先验证登录拿身份卡
        UserPrincipal principal = accessControl.requireCurrentUser();
        // 重新排进后台解析队列并返回 202 已受理
        return ResponseEntity.status(HttpStatus.ACCEPTED).body(documentService.retryIngestion(principal, id));
    }

    // 彻底删除一份文档以及它的所有切片和硬盘文件（DELETE /api/v1/documents/{id}）
    @DeleteMapping("/{id}")
    public ResponseEntity<Void> delete(@PathVariable UUID id) {
        // 先验证登录拿身份卡
        UserPrincipal principal = accessControl.requireCurrentUser();
        // 执行删除清理
        documentService.deleteDocument(principal, id);
        // 删除成功返回 204 无内容状态码
        return ResponseEntity.noContent().build();
    }
}
