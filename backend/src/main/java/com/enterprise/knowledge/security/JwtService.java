// 声明这个文件属于系统的安全权限模块
package com.enterprise.knowledge.security;

// 引入系统配置、用户实体、枚举、JWT 签发库以及加密和时间工具
import com.enterprise.knowledge.config.AppProperties;
import com.enterprise.knowledge.domain.entity.User;
import com.enterprise.knowledge.domain.enums.Department;
import com.enterprise.knowledge.domain.enums.UserRole;
import io.jsonwebtoken.Claims;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;
import org.springframework.stereotype.Service;

import javax.crypto.SecretKey;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Instant;
import java.util.Date;
import java.util.Optional;
import java.util.UUID;

// 电子通行证（JWT）制造与验票机：负责发证和辨别真假
@Service
public class JwtService {

    // 用来给通行证盖防伪章的秘密钥匙
    private final SecretKey secretKey;
    // 通行证的有效时长（单位是毫秒）
    private final long expirationMs;

    // 构造方法：启动时读取配置文件里的密钥和有效时间
    public JwtService(AppProperties properties) {
        // 把配置里的文字密钥加工成合规的加密钥匙
        this.secretKey = deriveKey(properties.getJwt().getSecret());
        // 记住通行证多久会过期
        this.expirationMs = properties.getJwt().getExpirationMs();
    }

    // 把原始密钥文字变成足够长、够结实的防伪印章钥匙
    private SecretKey deriveKey(String rawSecret) {
        // 如果配置文件没填密钥，就先用一把默认的开发测试钥匙顶上
        String safe = (rawSecret == null || rawSecret.isBlank())
                ? "default-dev-jwt-secret-key-min-32-bytes-change-in-production"
                : rawSecret;
        // 把文字按 UTF-8 编码转换成一串字节
        byte[] keyBytes = safe.getBytes(StandardCharsets.UTF_8);
        // 如果钥匙太短不够 32 字节，就用 SHA-256 哈希加工成正好 32 字节
        if (keyBytes.length < 32) {
            // 尝试调用加密库里的 SHA-256 算法
            try {
                // 把短密钥揉成标准 32 字节长度的字节数组
                keyBytes = MessageDigest.getInstance("SHA-256").digest(keyBytes);
            // 理论上 Java 一定内置 SHA-256，万一找不到就报错
            } catch (NoSuchAlgorithmException e) {
                // 抛出非法状态异常，提醒运行环境异常
                throw new IllegalStateException(e);
            }
        }
        // 用加工好的字节造出一把 HMAC 防伪印章钥匙
        return Keys.hmacShaKeyFor(keyBytes);
    }

    // 给登录成功的用户签发一张带过期时间和防伪章的通行证
    public String generateToken(User user) {
        // 记录现在这一刻的时间
        Instant now = Instant.now();
        // 算出通行证什么时候过期作废
        Instant expiry = now.plusMillis(expirationMs);
        // 开始拼装通行证内容并盖章打包成一长串加密文本
        return Jwts.builder()
                // 把用户 ID 写在“主人编号”栏
                .subject(user.getId().toString())
                // 写上用户所属的公司空间编号
                .claim("workspaceId", user.getWorkspaceId().toString())
                // 写上用户的邮箱
                .claim("email", user.getEmail())
                // 写上用户的姓名
                .claim("fullName", user.getFullName())
                // 写上用户的角色（比如管理员或普通员工）
                .claim("role", user.getRole().name())
                // 写上用户的部门（比如财务部或研发部）
                .claim("department", user.getDepartment().name())
                // 盖上发证日期
                .issuedAt(Date.from(now))
                // 盖上过期日期
                .expiration(Date.from(expiry))
                // 用秘密钥匙盖上防伪印章，别人改一个字都会穿帮
                .signWith(secretKey)
                // 压缩生成最终的 JWT 字符串
                .compact();
    }

    // 把通行证有效期从毫秒换算成秒，最少返回 1 秒
    public long getExpirationSeconds() {
        // 除以 1000 得到秒数，并保底不小于 1 秒
        return Math.max(1L, expirationMs / 1000L);
    }

    // 检查通行证（JWT）是不是真的、有没有过期，并读出里面的用户身份
    public Optional<UserPrincipal> parseToken(String token) {
        // 尝试验章并拆开通行证，任何篡改或过期都会跳进 catch
        try {
            // 用秘密钥匙验明防伪章并取出里面写着的所有字段
            Claims claims = Jwts.parser()
                    // 指定验章用的同一把秘密钥匙
                    .verifyWith(secretKey)
                    // 构建解析器
                    .build()
                    // 验证签名与有效期并解析内容
                    .parseSignedClaims(token)
                    // 拿到里面的信息载荷
                    .getPayload();

            // 读出用户唯一编号
            UUID userId = UUID.fromString(claims.getSubject());
            // 读出公司空间编号
            UUID workspaceId = UUID.fromString(claims.get("workspaceId", String.class));
            // 读出用户邮箱
            String email = claims.get("email", String.class);
            // 读出用户姓名
            String fullName = claims.get("fullName", String.class);
            // 读出用户角色并还原成枚举值
            UserRole role = UserRole.valueOf(claims.get("role", String.class));
            // 读出用户部门并还原成枚举值
            Department department = Department.valueOf(claims.get("department", String.class));
            // 组装成用户身份卡并放进 Optional 盒子里返回
            return Optional.of(new UserPrincipal(userId, workspaceId, email, fullName, role, department));
        // 通行证伪造、损坏或已过期时，不崩溃，直接返回空盒子
        } catch (Exception ex) {
            // 返回空结果，告诉保安这张票无效
            return Optional.empty();
        }
    }
}
