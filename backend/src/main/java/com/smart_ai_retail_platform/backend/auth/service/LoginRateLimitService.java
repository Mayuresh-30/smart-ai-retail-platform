package com.smart_ai_retail_platform.backend.auth.service;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Duration;
import java.time.Instant;
import java.util.HexFormat;
import java.util.Locale;

@Service
public class LoginRateLimitService {

    private final JdbcTemplate jdbcTemplate;
    private final int maxAttemptsPerAccount;
    private final int maxAttemptsPerIp;
    private final long windowMs;

    public LoginRateLimitService(
            JdbcTemplate jdbcTemplate,
            @Value("${app.security.login.max-attempts-per-account:5}") int maxAttemptsPerAccount,
            @Value("${app.security.login.max-attempts-per-ip:20}") int maxAttemptsPerIp,
            @Value("${app.security.login.window-ms:900000}") long windowMs
    ) {
        if (maxAttemptsPerAccount < 1 || maxAttemptsPerIp < 1 || windowMs < 1) {
            throw new IllegalArgumentException("Login rate-limit settings must be positive");
        }
        this.jdbcTemplate = jdbcTemplate;
        this.maxAttemptsPerAccount = maxAttemptsPerAccount;
        this.maxAttemptsPerIp = maxAttemptsPerIp;
        this.windowMs = windowMs;
    }

    public boolean isAccountBlocked(String email) {
        Instant cutoff = Instant.now().minusMillis(windowMs);
        return getAttempts(key("email", email.toLowerCase(Locale.ROOT)), cutoff) >= maxAttemptsPerAccount;
    }

    public boolean isIpBlocked(String ipAddress) {
        Instant cutoff = Instant.now().minusMillis(windowMs);
        return getAttempts(key("ip", ipAddress), cutoff) >= maxAttemptsPerIp;
    }

    public void recordFailure(String email, String ipAddress) {
        Instant now = Instant.now();
        record(key("email", email.toLowerCase(Locale.ROOT)), now);
        record(key("ip", ipAddress), now);
    }

    public void recordIpFailure(String ipAddress) {
        record(key("ip", ipAddress), Instant.now());
    }

    public void clearAccountFailures(String email) {
        jdbcTemplate.update(
                "DELETE FROM auth_login_attempt_bucket WHERE bucket_key = ?",
                key("email", email.toLowerCase(Locale.ROOT))
        );
    }

    @Scheduled(fixedDelayString = "${app.security.login.cleanup-interval-ms:3600000}")
    public void removeExpiredBuckets() {
        Instant now = Instant.now();
        jdbcTemplate.update(
                "DELETE FROM auth_login_attempt_bucket WHERE window_start < ?",
                java.sql.Timestamp.from(now.minus(Duration.ofDays(1)))
        );
        jdbcTemplate.update(
                "DELETE FROM auth_session WHERE expires_at < ?",
                java.sql.Timestamp.from(now.minus(Duration.ofDays(30)))
        );
    }

    private int getAttempts(String bucketKey, Instant cutoff) {
        Integer attempts = jdbcTemplate.query(
                "SELECT failed_attempts FROM auth_login_attempt_bucket "
                        + "WHERE bucket_key = ? AND window_start >= ?",
                statement -> {
                    statement.setString(1, bucketKey);
                    statement.setTimestamp(2, java.sql.Timestamp.from(cutoff));
                },
                resultSet -> resultSet.next() ? resultSet.getInt(1) : 0
        );
        return attempts == null ? 0 : attempts;
    }

    private void record(String bucketKey, Instant now) {
        java.sql.Timestamp timestamp = java.sql.Timestamp.from(now);
        java.sql.Timestamp cutoff = java.sql.Timestamp.from(now.minusMillis(windowMs));
        jdbcTemplate.update("""
                INSERT INTO auth_login_attempt_bucket (bucket_key, window_start, failed_attempts)
                VALUES (?, ?, 1)
                ON DUPLICATE KEY UPDATE
                    failed_attempts = CASE
                        WHEN window_start < ? THEN 1
                        ELSE failed_attempts + 1
                    END,
                    window_start = CASE
                        WHEN window_start < ? THEN ?
                        ELSE window_start
                    END
                """, bucketKey, timestamp, cutoff, cutoff, timestamp);
    }

    private String key(String scope, String value) {
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256")
                    .digest((scope + ":" + value).getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(digest);
        } catch (NoSuchAlgorithmException exception) {
            throw new IllegalStateException("SHA-256 is unavailable", exception);
        }
    }
}
