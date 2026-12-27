package com.smart_ai_retail_platform.backend.auth.repository;

import com.smart_ai_retail_platform.backend.auth.entity.AuthSession;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;

public interface AuthSessionRepository extends JpaRepository<AuthSession, String> {

    boolean existsByIdAndOwnerIdAndRevokedAtIsNullAndExpiresAtAfter(
            String id,
            Long ownerId,
            Instant now
    );

    @Modifying
    @Transactional
    @Query("""
            update AuthSession session
            set session.revokedAt = :revokedAt
            where session.ownerId = :ownerId and session.revokedAt is null
            """)
    int revokeAllForOwner(@Param("ownerId") Long ownerId, @Param("revokedAt") Instant revokedAt);

    @Modifying
    @Transactional
    @Query("""
            delete from AuthSession session
            where session.expiresAt < :cutoff
            """)
    int deleteExpiredBefore(@Param("cutoff") Instant cutoff);
}
