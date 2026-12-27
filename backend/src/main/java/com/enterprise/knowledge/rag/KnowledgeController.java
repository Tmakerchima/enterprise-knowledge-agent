package com.enterprise.knowledge.rag;

// 引入搜索请求/响应模型、权限控制工具以及 Spring Web 控制器注解
import com.enterprise.knowledge.rag.dto.RagDtos.KnowledgeSearchRequest;
import com.enterprise.knowledge.rag.dto.RagDtos.KnowledgeSearchResponse;
import com.enterprise.knowledge.security.AccessControlService;
import com.enterprise.knowledge.security.UserPrincipal;
import jakarta.validation.Valid;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

// 知识库检索接口前台：专门接待前端发来的混合/向量/关键词搜索测试请求
@RestController
@RequestMapping("/api/v1/knowledge")
public class KnowledgeController {

    // 背后真正干活的混合检索引擎服务
    private final HybridRetrievalService retrievalService;
    // 负责识别当前登录员工身份的门卫服务
    private final AccessControlService accessControl;

    // 构造函数：注入混合检索服务和门禁权限服务
    public KnowledgeController(HybridRetrievalService retrievalService, AccessControlService accessControl) {
        // 保存混合检索服务引用
        this.retrievalService = retrievalService;
        // 保存门禁权限服务引用
        this.accessControl = accessControl;
    }

    // 处理 POST /api/v1/knowledge/search 请求，带登录身份去查用户有权看的知识切片
    @PostMapping("/search")
    public ResponseEntity<KnowledgeSearchResponse> search(@Valid @RequestBody KnowledgeSearchRequest request) {
        // 先验证登录通行证，拿到当前用户的租户和角色信息
        UserPrincipal principal = accessControl.requireCurrentUser();
        // 执行带权限隔离的混合检索并把结果原样包装成 200 OK 返回
        return ResponseEntity.ok(retrievalService.search(principal, request));
    }
}