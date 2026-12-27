package com.smart_ai_retail_platform.backend.auth.service;

import com.smart_ai_retail_platform.backend.auth.dto.LoginRequest;
import com.smart_ai_retail_platform.backend.auth.dto.LoginResponse;
import com.smart_ai_retail_platform.backend.auth.entity.AuthSession;
import com.smart_ai_retail_platform.backend.auth.exception.InvalidRefreshTokenException;
import com.smart_ai_retail_platform.backend.auth.exception.LoginRateLimitException;
import com.smart_ai_retail_platform.backend.auth.principal.OwnerPrincipal;
import com.smart_ai_retail_platform.backend.auth.repository.AuthSessionRepository;
import com.smart_ai_retail_platform.backend.owner.repository.OwnerRepository;
import com.smart_ai_retail_platform.backend.owner.mapper.OwnerMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.AuthenticationException;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Service;

import java.time.Instant;
import java.util.UUID;

@Service
@RequiredArgsConstructor
public class AuthService {

    private final AuthenticationManager authenticationManager;
    private final JwtTokenService jwtTokenService;
    private final LoginRateLimitService loginRateLimitService;
    private final AuthSessionRepository authSessionRepository;
    private final OwnerMapper ownerMapper;
    private final OwnerRepository ownerRepository;
    private final RefreshTokenService refreshTokenService;

    public AuthResult login(LoginRequest request, String ipAddress) {
        String email = request.getEmail().trim().toLowerCase(java.util.Locale.ROOT);
        if (loginRateLimitService.isIpBlocked(ipAddress)) {
            throw new LoginRateLimitException();
        }
        if (loginRateLimitService.isAccountBlocked(email)) {
            loginRateLimitService.recordIpFailure(ipAddress);
            throw new BadCredentialsException("Invalid email or password");
        }

        Authentication authentication;
        try {
            authentication = authenticationManager.authenticate(
                    UsernamePasswordAuthenticationToken.unauthenticated(email, request.getPassword())
            );
        } catch (AuthenticationException exception) {
            loginRateLimitService.recordFailure(email, ipAddress);
            throw new BadCredentialsException("Invalid email or password");
        }

        OwnerPrincipal principal = (OwnerPrincipal) authentication.getPrincipal();
        loginRateLimitService.clearAccountFailures(email);
        Instant now = Instant.now();
        Instant expiresAt = now.plusMillis(refreshTokenService.getAbsoluteExpirationMs());
        String sessionId = UUID.randomUUID().toString();
        authSessionRepository.save(new AuthSession(sessionId, principal.getOwnerId(), expiresAt));
        RefreshTokenService.IssuedRefreshToken refreshToken = refreshTokenService.issue(
                principal.getOwnerId(),
                sessionId,
                expiresAt
        );

        LoginResponse response = LoginResponse.builder()
                .accessToken(jwtTokenService.createToken(principal.getOwnerId(), sessionId))
                .tokenType("Bearer")
                .expiresInSeconds(jwtTokenService.getExpirationSeconds())
                .owner(ownerRepository.findById(principal.getOwnerId())
                        .map(ownerMapper::toResponse)
                        .orElseThrow())
                .build();
        return new AuthResult(response, refreshToken.rawToken());
    }

    public AuthResult refresh(String rawRefreshToken) {
        if (rawRefreshToken == null || rawRefreshToken.isBlank()) {
            throw new InvalidRefreshTokenException();
        }
        RefreshTokenService.RotatedRefreshToken rotated =
                refreshTokenService.rotate(rawRefreshToken);

        LoginResponse response = LoginResponse.builder()
                .accessToken(jwtTokenService.createToken(rotated.ownerId(), rotated.sessionId()))
                .tokenType("Bearer")
                .expiresInSeconds(jwtTokenService.getExpirationSeconds())
                .owner(ownerRepository.findById(rotated.ownerId())
                        .map(ownerMapper::toResponse)
                        .orElseThrow())
                .build();
        return new AuthResult(response, rotated.rawToken());
    }

    public void logout(OwnerPrincipal principal) {
        authSessionRepository.findById(principal.getSessionId())
                .filter(session -> session.getOwnerId().equals(principal.getOwnerId()))
                .filter(session -> session.getRevokedAt() == null)
                .ifPresent(session -> {
                    session.revoke(Instant.now());
                    authSessionRepository.save(session);
                });
        refreshTokenService.revokeAllForSession(principal.getSessionId());
    }

    public void logoutAll(Long ownerId) {
        authSessionRepository.revokeAllForOwner(ownerId, Instant.now());
        refreshTokenService.revokeAllForOwner(ownerId);
    }

    public record AuthResult(LoginResponse response, String refreshToken) {
    }
}
