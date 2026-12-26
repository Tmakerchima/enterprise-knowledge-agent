package com.enterprise.knowledge.admin;

import com.enterprise.knowledge.admin.dto.AdminDtos.HealthResponse;
import com.enterprise.knowledge.ai.AiModelClient;
import com.enterprise.knowledge.rag.VectorStore;
import org.springframework.http.ResponseEntity;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.time.Instant;

@RestController
@RequestMapping("/api")
public class HealthController {

    private final JdbcTemplate jdbcTemplate;
    private final VectorStore vectorStore;
    private final AiModelClient aiModelClient;

    public HealthController(JdbcTemplate jdbcTemplate, VectorStore vectorStore, AiModelClient aiModelClient) {
        this.jdbcTemplate = jdbcTemplate;
        this.vectorStore = vectorStore;
        this.aiModelClient = aiModelClient;
    }

    @GetMapping("/health")
    public ResponseEntity<HealthResponse> health() {
        String dbStatus = "UP";
        try {
            jdbcTemplate.queryForObject("SELECT 1", Integer.class);
        } catch (Exception ex) {
            dbStatus = "DOWN";
        }
        String overall = "UP".equals(dbStatus) ? "UP" : "DEGRADED";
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
