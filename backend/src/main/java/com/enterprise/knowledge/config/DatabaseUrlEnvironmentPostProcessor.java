// 声明这个文件属于系统配置模块
package com.enterprise.knowledge.config;

// 引入 Spring 启动环境工具、网址解析器和字符编码工具
import org.springframework.boot.SpringApplication;
import org.springframework.boot.env.EnvironmentPostProcessor;
import org.springframework.core.env.ConfigurableEnvironment;
import org.springframework.core.env.MapPropertySource;

import java.net.URI;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.Map;

/**
 * Automatically converts Railway / Heroku style DATABASE_URL (postgresql://user:pass@host:port/db)
 * into spring.datasource.url / username / password when SPRING_DATASOURCE_URL is not explicitly provided.
 */
// 云端数据库地址翻译官：把云平台给的 DATABASE_URL 翻译成 Spring 认识的格式
public class DatabaseUrlEnvironmentPostProcessor implements EnvironmentPostProcessor {

    // 程序刚点火启动、还没连数据库时，先插手整理一遍环境变量
    @Override
    public void postProcessEnvironment(ConfigurableEnvironment environment, SpringApplication application) {
        // 先看看用户有没有自己手动配好标准的 SPRING_DATASOURCE_URL
        String explicitJdbc = environment.getProperty("SPRING_DATASOURCE_URL");
        // 如果已经配好了标准地址，就不多管闲事，直接退出
        if (explicitJdbc != null && !explicitJdbc.isBlank()) {
            // 尊重手动配置，结束翻译
            return;
        }
        // 读取云平台常见的 DATABASE_URL 环境变量
        String databaseUrl = environment.getProperty("DATABASE_URL");
        // 如果压根没配这个变量，也就没什么可翻译的
        if (databaseUrl == null || databaseUrl.isBlank()) {
            // 直接返回
            return;
        }
        // 如果它本来就已经是 jdbc: 开头，Spring 自己能看懂，不用翻
        if (databaseUrl.startsWith("jdbc:")) {
            // 无需转换，直接返回
            return;
        }
        // 如果是以 postgres:// 或 postgresql:// 开头的云端地址，就开始拆解翻译
        if (databaseUrl.startsWith("postgres://") || databaseUrl.startsWith("postgresql://")) {
            // 尝试按网址规则拆出主机、端口、账号和密码
            try {
                // 把字符串当成标准网址（URI）来拆零件
                URI uri = URI.create(databaseUrl);
                // 取出数据库服务器的网址或 IP
                String host = uri.getHost();
                // 取出端口号，如果没写就用 PostgreSQL 默认的 5432 端口
                int port = uri.getPort() > 0 ? uri.getPort() : 5432;
                // 取出路径部分（也就是数据库名称）
                String path = uri.getPath() != null ? uri.getPath() : "";
                // 取出问号后面附带的额外参数（比如 SSL 加密开关）
                String query = uri.getRawQuery();
                // 重新拼成 Java 数据库驱动认识的 jdbc:postgresql:// 地址
                String jdbcUrl = "jdbc:postgresql://" + host + ":" + port + path
                        + (query != null && !query.isBlank() ? "?" + query : "");

                // 准备一个小笔记本，记下翻译好的新配置项
                Map<String, Object> props = new HashMap<>();
                // 填上拼好的 JDBC 连接地址
                props.put("spring.datasource.url", jdbcUrl);
                // 指定使用 PostgreSQL 专属数据库驱动程序
                props.put("spring.datasource.driver-class-name", "org.postgresql.Driver");

                // 取出网址里藏着的“用户名:密码”部分
                String userInfo = uri.getRawUserInfo();
                // 如果地址里确实带了账号密码信息
                if (userInfo != null && !userInfo.isBlank()) {
                    // 按第一个冒号切成两半：前面是用户名，后面是密码
                    String[] parts = userInfo.split(":", 2);
                    // 把 URL 编码过的用户名解码还原，写进配置本
                    props.put("spring.datasource.username", URLDecoder.decode(parts[0], StandardCharsets.UTF_8));
                    // 如果有第二半，说明带了密码
                    if (parts.length > 1) {
                        // 把编码过的密码解码还原，也写进配置本
                        props.put("spring.datasource.password", URLDecoder.decode(parts[1], StandardCharsets.UTF_8));
                    }
                }
                // 把这张新配置本插到最高优先级，让 Spring 启动时马上用上
                environment.getPropertySources().addFirst(new MapPropertySource("railwayDatabaseUrl", props));
            // 如果地址格式太怪解析失败，就悄悄放弃，交回给默认配置兜底
            } catch (Exception ignored) {
                // Fall back to standard Spring properties if DATABASE_URL cannot be parsed
            }
        }
    }
}
