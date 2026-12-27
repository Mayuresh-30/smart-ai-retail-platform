package com.smart_ai_retail_platform.backend.auth.security;

import com.smart_ai_retail_platform.backend.auth.principal.OwnerPrincipal;
import com.smart_ai_retail_platform.backend.auth.repository.AuthSessionRepository;
import com.smart_ai_retail_platform.backend.auth.service.JwtTokenService;
import com.smart_ai_retail_platform.backend.auth.service.OwnerUserDetailsService;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.web.AuthenticationEntryPoint;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.time.Instant;

@Component
@RequiredArgsConstructor
public class JwtAuthenticationFilter extends OncePerRequestFilter {

    private final JwtTokenService jwtTokenService;
    private final OwnerUserDetailsService ownerUserDetailsService;
    private final AuthSessionRepository authSessionRepository;
    private final AuthenticationEntryPoint authenticationEntryPoint;

    @Override
    protected void doFilterInternal(
            HttpServletRequest request,
            HttpServletResponse response,
            FilterChain filterChain
    ) throws ServletException, IOException {
        String authorization = request.getHeader("Authorization");
        if (authorization == null || !authorization.startsWith("Bearer ")) {
            filterChain.doFilter(request, response);
            return;
        }

        try {
            String token = authorization.substring(7).trim();
            if (token.isEmpty()) {
                throw new IllegalArgumentException("Bearer token is empty");
            }

            JwtTokenService.TokenIdentity identity = jwtTokenService.extractIdentity(token);
            boolean activeSession = authSessionRepository
                    .existsByIdAndOwnerIdAndRevokedAtIsNullAndExpiresAtAfter(
                            identity.sessionId(),
                            identity.ownerId(),
                            Instant.now()
                    );
            if (!activeSession) {
                throw new IllegalArgumentException("JWT session is no longer active");
            }

            OwnerPrincipal principal = ownerUserDetailsService.loadByOwnerId(identity.ownerId())
                    .withSessionId(identity.sessionId());
            UsernamePasswordAuthenticationToken authentication =
                    UsernamePasswordAuthenticationToken.authenticated(
                            principal,
                            null,
                            principal.getAuthorities()
                    );
            SecurityContextHolder.getContext().setAuthentication(authentication);
        } catch (RuntimeException exception) {
            SecurityContextHolder.clearContext();
            authenticationEntryPoint.commence(
                    request,
                    response,
                    new BadCredentialsException("Bearer token is invalid or expired", exception)
            );
            return;
        }

        filterChain.doFilter(request, response);
    }
}
