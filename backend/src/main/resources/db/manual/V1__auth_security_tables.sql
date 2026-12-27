CREATE TABLE auth_session (
    id VARCHAR(36) NOT NULL PRIMARY KEY,
    owner_id BIGINT NOT NULL,
    expires_at TIMESTAMP NOT NULL,
    revoked_at TIMESTAMP NULL,
    INDEX idx_auth_session_owner (owner_id),
    INDEX idx_auth_session_expiry (expires_at),
    CONSTRAINT fk_auth_session_owner FOREIGN KEY (owner_id) REFERENCES owner (id)
);

CREATE TABLE auth_login_attempt_bucket (
    bucket_key CHAR(64) NOT NULL PRIMARY KEY,
    window_start TIMESTAMP NOT NULL,
    failed_attempts INTEGER NOT NULL,
    INDEX idx_auth_login_attempt_window (window_start)
);

CREATE TABLE auth_refresh_token (
    id VARCHAR(36) NOT NULL PRIMARY KEY,
    session_id VARCHAR(36) NOT NULL,
    owner_id BIGINT NOT NULL,
    token_hash CHAR(64) NOT NULL UNIQUE,
    family_id VARCHAR(36) NOT NULL,
    expires_at TIMESTAMP NOT NULL,
    absolute_expires_at TIMESTAMP NOT NULL,
    revoked_at TIMESTAMP NULL,
    replaced_by_token_id VARCHAR(36) NULL,
    created_at TIMESTAMP NOT NULL,
    INDEX idx_auth_refresh_session (session_id),
    INDEX idx_auth_refresh_owner (owner_id),
    INDEX idx_auth_refresh_family (family_id),
    INDEX idx_auth_refresh_expiry (expires_at),
    CONSTRAINT fk_auth_refresh_session FOREIGN KEY (session_id) REFERENCES auth_session (id),
    CONSTRAINT fk_auth_refresh_owner FOREIGN KEY (owner_id) REFERENCES owner (id)
);
