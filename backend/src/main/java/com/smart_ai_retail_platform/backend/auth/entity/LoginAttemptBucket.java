package com.smart_ai_retail_platform.backend.auth.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Index;
import jakarta.persistence.Table;

import java.time.Instant;

@Entity
@Table(
        name = "auth_login_attempt_bucket",
        indexes = @Index(name = "idx_auth_login_attempt_window", columnList = "window_start")
)
public class LoginAttemptBucket {

    @Id
    @Column(name = "bucket_key", length = 64, nullable = false)
    private String bucketKey;

    @Column(name = "window_start", nullable = false)
    private Instant windowStart;

    @Column(name = "failed_attempts", nullable = false)
    private int failedAttempts;

    protected LoginAttemptBucket() {
    }
}
