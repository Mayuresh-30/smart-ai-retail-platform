package com.smart_ai_retail_platform.backend.auth.repository;

import com.smart_ai_retail_platform.backend.auth.entity.AuthRefreshToken;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.List;
import java.util.Optional;

public interface AuthRefreshTokenRepository extends JpaRepository<AuthRefreshToken, String> {

    Optional<AuthRefreshToken> findByTokenHash(String tokenHash);

    List<AuthRefreshToken> findByFamilyId(String familyId);

    @Modifying
    @Transactional
    @Query("""
            update AuthRefreshToken token
            set token.revokedAt = :revokedAt
            where token.familyId = :familyId
              and token.revokedAt is null
            """)
    int revokeAllForFamily(
            @Param("familyId") String familyId,
            @Param("revokedAt") Instant revokedAt
    );

    @Modifying
    @Transactional
    @Query("""
            update AuthRefreshToken token
            set token.revokedAt = :revokedAt
            where token.sessionId = :sessionId
              and token.revokedAt is null
            """)
    int revokeAllForSession(
            @Param("sessionId") String sessionId,
            @Param("revokedAt") Instant revokedAt
    );

    @Modifying
    @Transactional
    @Query("""
            update AuthRefreshToken token
            set token.revokedAt = :revokedAt
            where token.ownerId = :ownerId
              and token.revokedAt is null
            """)
    int revokeAllForOwner(
            @Param("ownerId") Long ownerId,
            @Param("revokedAt") Instant revokedAt
    );

    @Modifying
    @Transactional
    @Query("""
            delete from AuthRefreshToken token
            where token.expiresAt < :cutoff
               or token.absoluteExpiresAt < :cutoff
               or (token.revokedAt is not null and token.revokedAt < :cutoff)
            """)
    int deleteExpiredOrRevokedBefore(@Param("cutoff") Instant cutoff);
}
