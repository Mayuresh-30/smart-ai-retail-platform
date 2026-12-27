package com.smart_ai_retail_platform.backend.auth.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Index;
import jakarta.persistence.Table;

import java.time.Instant;

@Entity
@Table(
        name = "auth_session",
        indexes = {
                @Index(name = "idx_auth_session_owner", columnList = "owner_id"),
                @Index(name = "idx_auth_session_expiry", columnList = "expires_at")
        }
)
public class AuthSession {

    @Id
    @Column(length = 36, nullable = false)
    private String id;

    @Column(name = "owner_id", nullable = false)
    private Long ownerId;

    @Column(name = "expires_at", nullable = false)
    private Instant expiresAt;

    @Column(name = "revoked_at")
    private Instant revokedAt;

    protected AuthSession() {
    }

    public AuthSession(String id, Long ownerId, Instant expiresAt) {
        this.id = id;
        this.ownerId = ownerId;
        this.expiresAt = expiresAt;
    }

    public String getId() {
        return id;
    }

    public Long getOwnerId() {
        return ownerId;
    }

    public Instant getExpiresAt() {
        return expiresAt;
    }

    public Instant getRevokedAt() {
        return revokedAt;
    }

    public void revoke(Instant revokedAt) {
        this.revokedAt = revokedAt;
    }
}
