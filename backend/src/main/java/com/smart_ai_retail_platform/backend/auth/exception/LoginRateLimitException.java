package com.smart_ai_retail_platform.backend.auth.exception;

public class LoginRateLimitException extends RuntimeException {

    public LoginRateLimitException() {
        super("Too many login attempts. Try again later.");
    }
}
