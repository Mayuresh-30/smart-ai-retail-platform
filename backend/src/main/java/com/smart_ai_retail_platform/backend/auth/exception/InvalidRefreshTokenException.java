package com.smart_ai_retail_platform.backend.auth.exception;

import org.springframework.security.core.AuthenticationException;

public class InvalidRefreshTokenException extends AuthenticationException {

    public InvalidRefreshTokenException() {
        super("Refresh token is invalid or expired");
    }
}
