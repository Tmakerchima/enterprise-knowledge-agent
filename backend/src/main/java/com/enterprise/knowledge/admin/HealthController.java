// 声明这个文件属于管理后台与系统监控模块
package com.enterprise.knowledge.admin;

// 引入健康报告盒子、AI 客户端、向量库接口和 Spring 数据库/网页组件
import com.enterprise.knowledge.admin.dto.AdminDtos.HealthResponse;
import com.enterprise.knowledge.ai.AiModelClient;
import com.enterprise.knowledge.rag.VectorStore;
import org.springframework.http.ResponseEntity;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.time.Instant;

// 系统体检医生：对外提供一个免登录的心跳接口，随时汇报服务器健不健康
@RestController
@RequestMapping("/api")
public class HealthController {

    // 用来轻轻敲一下数据库看它还活着没的工具
    private final JdbcTemplate jdbcTemplate;
    // 用来问向量存储现在跑在什么模式
    private final VectorStore vectorStore;
    // 用来问 AI 大脑用的是哪家模型、配好钥匙没
    private final AiModelClient aiModelClient;

    // 构造方法：把数据库工具、向量库和 AI 客户端交给体检医生
    public HealthController(JdbcTemplate jdbcTemplate, VectorStore vectorStore, AiModelClient aiModelClient) {
        // 保存 JDBC 模板
        this.jdbcTemplate = jdbcTemplate;
        // 保存向量存储
        this.vectorStore = vectorStore;
        // 保存 AI 客户端
        this.aiModelClient = aiModelClient;
    }

    // 公开的健康检查接口（GET /api/health），运维监控和前端启动都会来测脉搏
    @GetMapping("/health")
    public ResponseEntity<HealthResponse> health() {
        // 先乐观假设数据库是健康的“UP”
        String dbStatus = "UP";
        // 尝试让数据库算个最简单的“SELECT 1”来测试连通性
        try {
            // 执行最轻量的探活 SQL
            jdbcTemplate.queryForObject("SELECT 1", Integer.class);
        // 如果数据库连不上或超时报错，就把状态标为宕机
        } catch (Exception ex) {
            // 标记数据库失联
            dbStatus = "DOWN";
        }
        // 数据库正常整体就是 UP，数据库挂了整体就标为降级（DEGRADED）
        String overall = "UP".equals(dbStatus) ? "UP" : "DEGRADED";
        // 把数据库、向量模式、AI 供应商、模型名称和当前时间打包成体检单返回
        return ResponseEntity.ok(new HealthResponse(
                overall,
                dbStatus,
                vectorStore.mode(),
                aiModelClient.providerName(),
                aiModelClient.isConfigured(),
                aiModelClient.chatModelName(),
                aiModelClient.embeddingProviderName(),
                Instant.now()
        ));
    }
}
