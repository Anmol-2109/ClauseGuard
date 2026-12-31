package com.contractai.security;

import io.jsonwebtoken.Claims;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;
import org.springframework.stereotype.Service;

import javax.crypto.SecretKey;
import java.nio.charset.StandardCharsets;
import java.util.Date;
import java.util.UUID;

@Service
public class JwtService {

    private final JwtProperties properties;
    private final SecretKey signingKey;

    public JwtService(JwtProperties properties) {
        this.properties = properties;
        this.signingKey = Keys.hmacShaKeyFor(properties.secret().getBytes(StandardCharsets.UTF_8));
    }

    public String generateAccessToken(UUID userId, String email, String role) {
        return buildToken(userId, email, role, "ACCESS", properties.expirationMs());
    }

    public String generateRefreshToken(UUID userId, String email, String role) {
        return buildToken(userId, email, role, "REFRESH", properties.refreshExpirationMs());
    }

    private String buildToken(UUID userId, String email, String role, String tokenType, long ttlMs) {
        Date now = new Date();
        Date expiry = new Date(now.getTime() + ttlMs);
        return Jwts.builder()
                .id(UUID.randomUUID().toString())
                .subject(userId.toString())
                .claim("email", email)
                .claim("role", role)
                .claim("type", tokenType)
                .issuedAt(now)
                .expiration(expiry)
                .signWith(signingKey)
                .compact();
    }

    public Claims parseClaims(String token) {
        return Jwts.parser()
                .verifyWith(signingKey)
                .build()
                .parseSignedClaims(token)
                .getPayload();
    }

    public boolean isValidAccessToken(String token) {
        Claims claims = parseClaims(token);
        return "ACCESS".equals(claims.get("type", String.class))
                && claims.getExpiration().after(new Date());
    }

    public boolean isValidRefreshToken(String token) {
        Claims claims = parseClaims(token);
        return "REFRESH".equals(claims.get("type", String.class))
                && claims.getExpiration().after(new Date());
    }

    public UUID extractUserId(String token) {
        return UUID.fromString(parseClaims(token).getSubject());
    }

    public String extractTokenId(String token) {
        return parseClaims(token).getId();
    }

    public long remainingTtlMs(String token) {
        Date exp = parseClaims(token).getExpiration();
        return Math.max(1000L, exp.getTime() - System.currentTimeMillis());
    }
}
