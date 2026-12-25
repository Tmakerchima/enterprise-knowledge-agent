package com.enterprise.knowledge.security;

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

@Service
public class JwtService {

    private final SecretKey secretKey;
    private final long expirationMs;

    public JwtService(AppProperties properties) {
        this.secretKey = deriveKey(properties.getJwt().getSecret());
        this.expirationMs = properties.getJwt().getExpirationMs();
    }

    private SecretKey deriveKey(String rawSecret) {
        String safe = (rawSecret == null || rawSecret.isBlank())
                ? "default-dev-jwt-secret-key-min-32-bytes-change-in-production"
                : rawSecret;
        byte[] keyBytes = safe.getBytes(StandardCharsets.UTF_8);
        if (keyBytes.length < 32) {
            try {
                keyBytes = MessageDigest.getInstance("SHA-256").digest(keyBytes);
            } catch (NoSuchAlgorithmException e) {
                throw new IllegalStateException(e);
            }
        }
        return Keys.hmacShaKeyFor(keyBytes);
    }

    public String generateToken(User user) {
        Instant now = Instant.now();
        Instant expiry = now.plusMillis(expirationMs);
        return Jwts.builder()
                .subject(user.getId().toString())
                .claim("workspaceId", user.getWorkspaceId().toString())
                .claim("email", user.getEmail())
                .claim("fullName", user.getFullName())
                .claim("role", user.getRole().name())
                .claim("department", user.getDepartment().name())
                .issuedAt(Date.from(now))
                .expiration(Date.from(expiry))
                .signWith(secretKey)
                .compact();
    }

    public long getExpirationSeconds() {
        return Math.max(1L, expirationMs / 1000L);
    }

    public Optional<UserPrincipal> parseToken(String token) {
        try {
            Claims claims = Jwts.parser()
                    .verifyWith(secretKey)
                    .build()
                    .parseSignedClaims(token)
                    .getPayload();

            UUID userId = UUID.fromString(claims.getSubject());
            UUID workspaceId = UUID.fromString(claims.get("workspaceId", String.class));
            String email = claims.get("email", String.class);
            String fullName = claims.get("fullName", String.class);
            UserRole role = UserRole.valueOf(claims.get("role", String.class));
            Department department = Department.valueOf(claims.get("department", String.class));
            return Optional.of(new UserPrincipal(userId, workspaceId, email, fullName, role, department));
        } catch (Exception ex) {
            return Optional.empty();
        }
    }
}
