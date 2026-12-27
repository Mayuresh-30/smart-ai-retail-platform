package com.smart_ai_retail_platform.backend.auth.service;

import com.smart_ai_retail_platform.backend.auth.entity.AuthRefreshToken;
import com.smart_ai_retail_platform.backend.auth.entity.AuthSession;
import com.smart_ai_retail_platform.backend.auth.exception.InvalidRefreshTokenException;
import com.smart_ai_retail_platform.backend.auth.repository.AuthRefreshTokenRepository;
import com.smart_ai_retail_platform.backend.auth.repository.AuthSessionRepository;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.scheduling.annotation.Scheduled;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.time.Instant;
import java.util.Base64;
import java.util.HexFormat;
import java.util.UUID;

@Service
public class RefreshTokenService {

    private final AuthRefreshTokenRepository refreshTokenRepository;
    private final AuthSessionRepository authSessionRepository;
    private final SecureRandom secureRandom = new SecureRandom();
    private final long expirationMs;
    private final long absoluteExpirationMs;

    public RefreshTokenService(
            AuthRefreshTokenRepository refreshTokenRepository,
            AuthSessionRepository authSessionRepository,
            @Value("${app.security.refresh.expiration-ms:604800000}") long expirationMs,
            @Value("${app.security.refresh.absolute-expiration-ms:2592000000}") long absoluteExpirationMs
    ) {
        if (expirationMs <= 0 || absoluteExpirationMs <= 0) {
            throw new IllegalArgumentException("Refresh token expirations must be greater than zero");
        }
        if (absoluteExpirationMs < expirationMs) {
            throw new IllegalArgumentException("Absolute refresh expiration must be greater than idle expiration");
        }
        this.refreshTokenRepository = refreshTokenRepository;
        this.authSessionRepository = authSessionRepository;
        this.expirationMs = expirationMs;
        this.absoluteExpirationMs = absoluteExpirationMs;
    }

    public long getExpirationMs() {
        return expirationMs;
    }

    public long getAbsoluteExpirationMs() {
        return absoluteExpirationMs;
    }

    public IssuedRefreshToken issue(
            Long ownerId,
            String sessionId,
            Instant absoluteExpiresAt
    ) {
        return issue(ownerId, sessionId, UUID.randomUUID().toString(), absoluteExpiresAt);
    }

    private IssuedRefreshToken issue(
            Long ownerId,
            String sessionId,
            String familyId,
            Instant absoluteExpiresAt
    ) {
        Instant now = Instant.now();
        String rawToken = generateRawToken();
        String recordId = UUID.randomUUID().toString();
        AuthRefreshToken refreshToken = new AuthRefreshToken(
                recordId,
                sessionId,
                ownerId,
                hash(rawToken),
                familyId,
                now.plusMillis(expirationMs),
                absoluteExpiresAt,
                now
        );
        refreshTokenRepository.save(refreshToken);
        return new IssuedRefreshToken(rawToken, sessionId, ownerId);
    }

    @Transactional
    public RotatedRefreshToken rotate(String rawToken) {
        if (rawToken == null || rawToken.isBlank()) {
            throw new InvalidRefreshTokenException();
        }

        Instant now = Instant.now();
        AuthRefreshToken current = refreshTokenRepository.findByTokenHash(hash(rawToken))
                .orElseThrow(InvalidRefreshTokenException::new);

        if (current.getRevokedAt() != null) {
            if (current.getReplacedByTokenId() != null) {
                refreshTokenRepository.revokeAllForFamily(current.getFamilyId(), now);
                authSessionRepository.findById(current.getSessionId())
                        .ifPresent(session -> {
                            session.revoke(now);
                            authSessionRepository.save(session);
                        });
            }
            throw new InvalidRefreshTokenException();
        }

        if (now.isAfter(current.getExpiresAt()) || now.isAfter(current.getAbsoluteExpiresAt())) {
            current.revoke(now);
            refreshTokenRepository.save(current);
            throw new InvalidRefreshTokenException();
        }

        AuthSession session = authSessionRepository.findById(current.getSessionId())
                .orElseThrow(InvalidRefreshTokenException::new);
        if (!session.getOwnerId().equals(current.getOwnerId())
                || session.getRevokedAt() != null
                || now.isAfter(session.getExpiresAt())) {
            refreshTokenRepository.revokeAllForFamily(current.getFamilyId(), now);
            throw new InvalidRefreshTokenException();
        }

        String replacementId = UUID.randomUUID().toString();
        current.rotateTo(replacementId, now);
        refreshTokenRepository.save(current);

        String rawReplacement = generateRawToken();
        AuthRefreshToken replacement = new AuthRefreshToken(
                replacementId,
                current.getSessionId(),
                current.getOwnerId(),
                hash(rawReplacement),
                current.getFamilyId(),
                now.plusMillis(expirationMs),
                current.getAbsoluteExpiresAt(),
                now
        );
        refreshTokenRepository.save(replacement);

        return new RotatedRefreshToken(
                rawReplacement,
                current.getSessionId(),
                current.getOwnerId()
        );
    }

    public void revokeAllForSession(String sessionId) {
        refreshTokenRepository.revokeAllForSession(sessionId, Instant.now());
    }

    public void revokeAllForOwner(Long ownerId) {
        refreshTokenRepository.revokeAllForOwner(ownerId, Instant.now());
    }

    @Scheduled(fixedDelayString = "${app.security.login.cleanup-interval-ms:3600000}")
    public void removeExpiredAndRevokedTokens() {
        Instant cutoff = Instant.now().minusMillis(expirationMs);
        refreshTokenRepository.deleteExpiredOrRevokedBefore(cutoff);
        authSessionRepository.deleteExpiredBefore(Instant.now().minusMillis(absoluteExpirationMs));
    }

    private String generateRawToken() {
        byte[] bytes = new byte[32];
        secureRandom.nextBytes(bytes);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
    }

    private String hash(String rawToken) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            byte[] hashed = digest.digest(rawToken.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(hashed);
        } catch (NoSuchAlgorithmException exception) {
            throw new IllegalStateException("SHA-256 is unavailable", exception);
        }
    }

    public record IssuedRefreshToken(
            String rawToken,
            String sessionId,
            Long ownerId
    ) {
    }

    public record RotatedRefreshToken(
            String rawToken,
            String sessionId,
            Long ownerId
    ) {
    }
}
