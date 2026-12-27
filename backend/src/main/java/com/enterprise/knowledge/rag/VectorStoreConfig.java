package com.enterprise.knowledge.rag;

// 引入应用配置、切片数据库仓库以及 Spring 配置和 JDBC 数据库连接工具
import com.enterprise.knowledge.config.AppProperties;
import com.enterprise.knowledge.repository.DocumentChunkRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.jdbc.core.JdbcTemplate;

import javax.sql.DataSource;
import java.sql.Connection;

// 向量库模式装配厂：启动时自动侦测数据库有没有装 pgvector 插件，智能挑选最合适的向量引擎
@Configuration
public class VectorStoreConfig {

    // 日志记录器，用来在启动时汇报最终选了哪种向量引擎
    private static final Logger log = LoggerFactory.getLogger(VectorStoreConfig.class);

    // 根据配置（auto / pgvector / jdbc）装配并向 Spring 注册唯一的向量仓库 Bean
    @Bean
    public VectorStore vectorStore(AppProperties appProperties,
                                   DataSource dataSource,
                                   JdbcTemplate jdbcTemplate,
                                   DocumentChunkRepository chunkRepository) {
        // 读取配置的向量库模式，没填就默认走智能自动探测 auto
        String configuredMode = appProperties.getVectorStore().getMode() == null
                ? "auto"
                : appProperties.getVectorStore().getMode().trim().toLowerCase();

        // 先备好万能兼容的 JDBC 精确余弦相似度向量引擎（H2 和普通 PG 都能用）
        JdbcCosineVectorStore jdbcStore = new JdbcCosineVectorStore(chunkRepository);

        // 如果管理员明确指定只用 jdbc 模式，直接启用它
        if ("jdbc".equals(configuredMode)) {
            // 打印启用的模式日志
            log.info("VectorStore configured explicitly in 'jdbc' mode (exact cosine similarity)");
            // 返回 JDBC 余弦向量库
            return jdbcStore;
        }

        // 探测当前连的是不是 PostgreSQL 数据库
        boolean isPostgres = isPostgreSql(dataSource);
        // 只有在 PostgreSQL 上才进一步探查有没有安装 pgvector 扩展插件
        boolean pgVectorAvailable = isPostgres && isPgVectorAvailable(jdbcTemplate);

        // 如果管理员强制要求 pgvector 模式，装了就启用，没装就启动报错提醒
        if ("pgvector".equals(configuredMode)) {
            // 强制模式下没有插件就直接中断启动，绝不偷偷降级
            if (!pgVectorAvailable) {
                // 抛出明确的缺失扩展异常
                throw new IllegalStateException(
                        "app.vector-store.mode=pgvector was requested, but PostgreSQL pgvector extension is not installed.");
            }
            // 创建原生 pgvector 向量库实例
            PgVectorStore pgStore = new PgVectorStore(jdbcTemplate, chunkRepository, jdbcStore);
            // 自动建好 vector 扩展、列、索引并回填缺失向量
            pgStore.initializeExtensionAndColumn();
            // 记录原生 pgvector 启动成功日志
            log.info("VectorStore initialized in native 'pgvector' mode");
            // 返回原生 pgvector 向量库
            return pgStore;
        }

        // auto 自动探测模式：有 pgvector 就优先用最快的原生引擎，没有或失败就平滑切回 JDBC 模式
        if (pgVectorAvailable) {
            // 尝试初始化 pgvector 扩展与原生列
            try {
                // 实例化 pgvector 向量库
                PgVectorStore pgStore = new PgVectorStore(jdbcTemplate, chunkRepository, jdbcStore);
                // 执行启动初始化和存量向量回填
                pgStore.initializeExtensionAndColumn();
                // 汇报自动探测成功启用 pgvector
                log.info("VectorStore auto-detected PostgreSQL pgvector extension -> using 'pgvector' mode");
                // 返回原生 pgvector 引擎
                return pgStore;
            } catch (Exception ex) {
                // 初始化意外失败时记一条警告，自动优雅退回 JDBC 模式保证服务能正常启动
                log.warn("pgvector initialization failed ({}); falling back to 'jdbc' exact cosine mode", ex.getMessage());
            }
        } else {
            // 环境里没装 pgvector 时记录原因，直接使用通用 JDBC 引擎
            log.info("VectorStore auto-detection: pgvector not available (postgres={}); using 'jdbc' exact cosine mode", isPostgres);
        }
        // 返回兜底的 JDBC 精确余弦相似度向量库
        return jdbcStore;
    }

    // 看一眼数据库连接元数据里的产品名，判断底层是不是 PostgreSQL
    private boolean isPostgreSql(DataSource dataSource) {
        // 借一条数据库连接读完元信息后自动归还
        try (Connection conn = dataSource.getConnection()) {
            // 获取数据库产品名称（比如 PostgreSQL、H2）
            String product = conn.getMetaData().getDatabaseProductName();
            // 名字里包含 postgresql 就认定是 PG 数据库
            return product != null && product.toLowerCase().contains("postgresql");
        } catch (Exception e) {
            // 连库检查异常时保守返回 false
            return false;
        }
    }

    // 查 PostgreSQL 的系统扩展表，确认服务器上装了名为 vector 的 pgvector 插件
    private boolean isPgVectorAvailable(JdbcTemplate jdbcTemplate) {
        // 查询 pg_available_extensions 系统目录
        try {
            // 统计名为 vector 的可用扩展数量
            Integer count = jdbcTemplate.queryForObject(
                    "SELECT COUNT(*) FROM pg_available_extensions WHERE name = 'vector'", Integer.class);
            // 查到大于 0 条记录说明 pgvector 可用
            return count != null && count > 0;
        } catch (Exception e) {
            // 查询报错（比如在非 PG 库或权限不足）时返回 false
            return false;
        }
    }
}