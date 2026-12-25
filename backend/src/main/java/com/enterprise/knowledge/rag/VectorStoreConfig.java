package com.enterprise.knowledge.rag;

import com.enterprise.knowledge.config.AppProperties;
import com.enterprise.knowledge.repository.DocumentChunkRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.jdbc.core.JdbcTemplate;

import javax.sql.DataSource;
import java.sql.Connection;

@Configuration
public class VectorStoreConfig {

    private static final Logger log = LoggerFactory.getLogger(VectorStoreConfig.class);

    @Bean
    public VectorStore vectorStore(AppProperties appProperties,
                                   DataSource dataSource,
                                   JdbcTemplate jdbcTemplate,
                                   DocumentChunkRepository chunkRepository) {
        String configuredMode = appProperties.getVectorStore().getMode() == null
                ? "auto"
                : appProperties.getVectorStore().getMode().trim().toLowerCase();

        JdbcCosineVectorStore jdbcStore = new JdbcCosineVectorStore(chunkRepository);

        if ("jdbc".equals(configuredMode)) {
            log.info("VectorStore configured explicitly in 'jdbc' mode (exact cosine similarity)");
            return jdbcStore;
        }

        boolean isPostgres = isPostgreSql(dataSource);
        boolean pgVectorAvailable = isPostgres && isPgVectorAvailable(jdbcTemplate);

        if ("pgvector".equals(configuredMode)) {
            if (!pgVectorAvailable) {
                throw new IllegalStateException(
                        "app.vector-store.mode=pgvector was requested, but PostgreSQL pgvector extension is not installed.");
            }
            PgVectorStore pgStore = new PgVectorStore(jdbcTemplate, chunkRepository, jdbcStore);
            pgStore.initializeExtensionAndColumn();
            log.info("VectorStore initialized in native 'pgvector' mode");
            return pgStore;
        }

        // auto mode
        if (pgVectorAvailable) {
            try {
                PgVectorStore pgStore = new PgVectorStore(jdbcTemplate, chunkRepository, jdbcStore);
                pgStore.initializeExtensionAndColumn();
                log.info("VectorStore auto-detected PostgreSQL pgvector extension -> using 'pgvector' mode");
                return pgStore;
            } catch (Exception ex) {
                log.warn("pgvector initialization failed ({}); falling back to 'jdbc' exact cosine mode", ex.getMessage());
            }
        } else {
            log.info("VectorStore auto-detection: pgvector not available (postgres={}); using 'jdbc' exact cosine mode", isPostgres);
        }
        return jdbcStore;
    }

    private boolean isPostgreSql(DataSource dataSource) {
        try (Connection conn = dataSource.getConnection()) {
            String product = conn.getMetaData().getDatabaseProductName();
            return product != null && product.toLowerCase().contains("postgresql");
        } catch (Exception e) {
            return false;
        }
    }

    private boolean isPgVectorAvailable(JdbcTemplate jdbcTemplate) {
        try {
            Integer count = jdbcTemplate.queryForObject(
                    "SELECT COUNT(*) FROM pg_available_extensions WHERE name = 'vector'", Integer.class);
            return count != null && count > 0;
        } catch (Exception e) {
            return false;
        }
    }
}
