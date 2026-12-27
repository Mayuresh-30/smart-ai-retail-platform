package com.smart_ai_retail_platform.backend.auth.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Index;
import jakarta.persistence.Table;

import java.time.Instant;

@Entity
@Table(
        name = "auth_refresh_token",
        indexes = {
                @Index(name = "idx_auth_refresh_session", columnList = "session_id"),
                @Index(name = "idx_auth_refresh_owner", columnList = "owner_id"),
                @Index(name = "idx_auth_refresh_family", columnList = "family_id"),
                @Index(name = "idx_auth_refresh_expiry", columnList = "expires_at")
        }
)
public class AuthRefreshToken {

    @Id
    @Column(length = 36, nullable = false)
    private String id;

    @Column(name = "session_id", length = 36, nullable = false)
    private String sessionId;

    @Column(name = "owner_id", nullable = false)
    private Long ownerId;

    @Column(name = "token_hash", length = 64, nullable = false, unique = true)
    private String tokenHash;

    @Column(name = "family_id", length = 36, nullable = false)
    private String familyId;

    @Column(name = "expires_at", nullable = false)
    private Instant expiresAt;

    @Column(name = "absolute_expires_at", nullable = false)
    private Instant absoluteExpiresAt;

    @Column(name = "revoked_at")
    private Instant revokedAt;

    @Column(name = "replaced_by_token_id", length = 36)
    private String replacedByTokenId;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    protected AuthRefreshToken() {
    }

    public AuthRefreshToken(
            String id,
            String sessionId,
            Long ownerId,
            String tokenHash,
            String familyId,
            Instant expiresAt,
            Instant absoluteExpiresAt,
            Instant createdAt
    ) {
        this.id = id;
        this.sessionId = sessionId;
        this.ownerId = ownerId;
        this.tokenHash = tokenHash;
        this.familyId = familyId;
        this.expiresAt = expiresAt;
        this.absoluteExpiresAt = absoluteExpiresAt;
        this.createdAt = createdAt;
    }

    public String getId() {
        return id;
    }

    public String getSessionId() {
        return sessionId;
    }

    public Long getOwnerId() {
        return ownerId;
    }

    public String getFamilyId() {
        return familyId;
    }

    public Instant getExpiresAt() {
        return expiresAt;
    }

    public Instant getAbsoluteExpiresAt() {
        return absoluteExpiresAt;
    }

    public Instant getRevokedAt() {
        return revokedAt;
    }

    public String getReplacedByTokenId() {
        return replacedByTokenId;
    }

    public void rotateTo(String replacementId, Instant revokedAt) {
        this.revokedAt = revokedAt;
        this.replacedByTokenId = replacementId;
    }

    public void revoke(Instant revokedAt) {
        this.revokedAt = revokedAt;
    }
}
