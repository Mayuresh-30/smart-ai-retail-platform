package com.smart_ai_retail_platform.backend.auth.service;

import io.jsonwebtoken.Claims;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.io.Decoders;
import io.jsonwebtoken.security.Keys;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import javax.crypto.SecretKey;
import java.time.Instant;
import java.util.Date;

@Service
public class JwtTokenService {

    private final SecretKey signingKey;
    private final long expirationMs;

    public JwtTokenService(
            @Value("${app.security.jwt.secret}") String configuredSecret,
            @Value("${app.security.jwt.expiration-ms:900000}") long expirationMs
    ) {
        if (configuredSecret == null || configuredSecret.isBlank()) {
            throw new IllegalArgumentException("JWT signing secret is required");
        }
        byte[] keyBytes;
        try {
            keyBytes = Decoders.BASE64.decode(configuredSecret);
        } catch (RuntimeException exception) {
            throw new IllegalArgumentException(
                    "JWT signing secret must be Base64 encoded",
                    exception
            );
        }
        if (keyBytes.length < 32) {
            throw new IllegalArgumentException("JWT signing secret must contain at least 32 bytes");
        }
        this.signingKey = Keys.hmacShaKeyFor(keyBytes);
        if (expirationMs <= 0) {
            throw new IllegalArgumentException("JWT expiration must be greater than zero");
        }
        this.expirationMs = expirationMs;
    }

    public String createToken(Long ownerId, String sessionId) {
        Instant issuedAt = Instant.now();
        Instant expiresAt = issuedAt.plusMillis(expirationMs);

        return Jwts.builder()
                .subject(ownerId.toString())
                .claim("sid", sessionId)
                .issuedAt(Date.from(issuedAt))
                .expiration(Date.from(expiresAt))
                .signWith(signingKey)
                .compact();
    }

    public TokenIdentity extractIdentity(String token) {
        Claims claims = Jwts.parser()
                .verifyWith(signingKey)
                .build()
                .parseSignedClaims(token)
                .getPayload();

        String sessionId = claims.get("sid", String.class);
        if (sessionId == null || sessionId.isBlank()) {
            throw new IllegalArgumentException("JWT session identifier is missing");
        }
        return new TokenIdentity(Long.valueOf(claims.getSubject()), sessionId);
    }

    public long getExpirationSeconds() {
        return expirationMs / 1000;
    }

    public long getExpirationMs() {
        return expirationMs;
    }

    public record TokenIdentity(Long ownerId, String sessionId) {
    }
}
