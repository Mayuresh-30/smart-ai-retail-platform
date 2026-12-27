package com.smart_ai_retail_platform.backend.auth.controller;

import com.smart_ai_retail_platform.backend.auth.dto.LoginRequest;
import com.smart_ai_retail_platform.backend.auth.dto.LoginResponse;
import com.smart_ai_retail_platform.backend.auth.exception.InvalidRefreshTokenException;
import com.smart_ai_retail_platform.backend.auth.principal.OwnerPrincipal;
import com.smart_ai_retail_platform.backend.auth.service.AuthService;
import com.smart_ai_retail_platform.backend.auth.service.RefreshTokenService;
import com.smart_ai_retail_platform.backend.common.response.ApiResponse;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.http.ResponseCookie;
import org.springframework.security.core.Authentication;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.bind.annotation.CookieValue;

import java.time.Duration;

@RestController
@RequestMapping("/api/auth")
@RequiredArgsConstructor
public class AuthController {

    private final AuthService authService;
    private final RefreshTokenService refreshTokenService;

    @Value("${app.security.refresh.cookie-secure:false}")
    private boolean refreshCookieSecure;

    private static final String REFRESH_COOKIE_NAME = "refresh_token";

    @PostMapping("/login")
    public ResponseEntity<ApiResponse<LoginResponse>> login(
            @Valid @RequestBody LoginRequest request,
            HttpServletRequest servletRequest,
            HttpServletResponse servletResponse
    ) {
        AuthService.AuthResult result = authService.login(request, servletRequest.getRemoteAddr());
        servletResponse.addHeader(
                "Set-Cookie",
                refreshCookie(result.refreshToken(), refreshTokenService.getExpirationMs()).toString()
        );
        return ResponseEntity.ok(new ApiResponse<>(true, "Login Successful", result.response()));
    }

    @PostMapping("/refresh")
    public ResponseEntity<ApiResponse<LoginResponse>> refresh(
            @CookieValue(name = REFRESH_COOKIE_NAME, required = false) String refreshToken,
            HttpServletResponse servletResponse
    ) {
        try {
            AuthService.AuthResult result = authService.refresh(refreshToken);
            servletResponse.addHeader(
                    "Set-Cookie",
                    refreshCookie(result.refreshToken(), refreshTokenService.getExpirationMs()).toString()
            );
            return ResponseEntity.ok(new ApiResponse<>(true, "Token refresh successful", result.response()));
        } catch (InvalidRefreshTokenException exception) {
            clearRefreshCookie(servletResponse);
            throw exception;
        }
    }

    @PostMapping("/logout")
    public ResponseEntity<ApiResponse<Void>> logout(
            Authentication authentication,
            HttpServletResponse servletResponse
    ) {
        authService.logout((OwnerPrincipal) authentication.getPrincipal());
        clearRefreshCookie(servletResponse);
        return ResponseEntity.ok(new ApiResponse<>(true, "Logout Successful", null));
    }

    @PostMapping("/logout-all")
    public ResponseEntity<ApiResponse<Void>> logoutAll(
            Authentication authentication,
            HttpServletResponse servletResponse
    ) {
        OwnerPrincipal principal = (OwnerPrincipal) authentication.getPrincipal();
        authService.logoutAll(principal.getOwnerId());
        clearRefreshCookie(servletResponse);
        return ResponseEntity.status(HttpStatus.OK)
                .body(new ApiResponse<>(true, "All sessions logged out", null));
    }

    private ResponseCookie refreshCookie(String rawToken, long maxAgeMs) {
        return ResponseCookie.from(REFRESH_COOKIE_NAME, rawToken)
                .httpOnly(true)
                .secure(refreshCookieSecure)
                .sameSite("Strict")
                .path("/api/auth")
                .maxAge(Duration.ofMillis(maxAgeMs))
                .build();
    }

    private void clearRefreshCookie(HttpServletResponse servletResponse) {
        ResponseCookie cookie = ResponseCookie.from(REFRESH_COOKIE_NAME, "")
                .httpOnly(true)
                .secure(refreshCookieSecure)
                .sameSite("Strict")
                .path("/api/auth")
                .maxAge(Duration.ZERO)
                .build();
        servletResponse.addHeader("Set-Cookie", cookie.toString());
    }
}
