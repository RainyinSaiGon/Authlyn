package com.authlyn.modules.identity.repository;

import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.data.domain.Limit;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import com.authlyn.modules.identity.domain.SessionEntity;
import com.authlyn.modules.identity.domain.UserEntity;

public interface SessionJpaRepository extends JpaRepository<SessionEntity, UUID> {

    List<SessionEntity> findByUserId(UUID userId);

    Optional<SessionEntity> findByBrowserTokenHash(String browserTokenHash);

    List<SessionEntity> findByUserIdOrderByCreatedAtDesc(UUID userId, Limit limit);

    @Modifying
    @Query("UPDATE SessionEntity s SET s.revokedAt = :revokedAt, s.revokeReason = :reason WHERE s.id = :sessionId AND s.revokedAt IS NULL")
    void revoke(@Param("sessionId") UUID sessionId, @Param("revokedAt") Instant revokedAt, @Param("reason") String reason);

    @Modifying
    @Query("UPDATE SessionEntity s SET s.revokedAt = :revokedAt, s.revokeReason = :reason WHERE s.userId = :userId AND s.revokedAt IS NULL")
    void revokeAllByUserId(@Param("userId") UUID userId, @Param("revokedAt") Instant revokedAt, @Param("reason") String reason);

    @Query("SELECT COUNT(s) FROM SessionEntity s WHERE s.revokedAt IS NULL AND s.expiresAt > :now")
    long countActive(@Param("now") Instant now);

    long countByCreatedAtAfter(Instant since);

    @Query("""
            SELECT s AS session, u AS user FROM SessionEntity s JOIN UserEntity u ON u.id = s.userId
            WHERE u.deletedAt IS NULL AND s.revokedAt IS NULL AND s.expiresAt > :now
            ORDER BY s.lastSeenAt DESC, s.id
            """)
    Page<SessionWithUser> findActiveWithUser(@Param("now") Instant now, Pageable pageable);

    @Query("""
            SELECT s AS session, u AS user FROM SessionEntity s JOIN UserEntity u ON u.id = s.userId
            WHERE u.deletedAt IS NULL
            ORDER BY s.createdAt DESC, s.id
            """)
    List<SessionWithUser> findNewestWithUser(Limit limit);

    @Query("""
            SELECT s FROM SessionEntity s
            WHERE s.userId = :userId AND s.revokedAt IS NULL AND s.expiresAt > :now
            ORDER BY s.lastSeenAt DESC, s.id
            """)
    List<SessionEntity> findActiveByUserId(@Param("userId") UUID userId, @Param("now") Instant now);

    @Query("SELECT s.userId AS userId, MAX(s.lastSeenAt) AS lastSeenAt FROM SessionEntity s WHERE s.userId IN :userIds GROUP BY s.userId")
    List<LastSeen> findLastSeenByUserIds(@Param("userIds") Collection<UUID> userIds);

    /** Sessions started per UTC day since {@code since}, keyed by days since 1970-01-01. Days without any are absent. */
    @Query(value = """
            SELECT CAST(FLOOR(EXTRACT(EPOCH FROM created_at) / 86400) AS BIGINT) AS epochDay, COUNT(*) AS total
            FROM sessions
            WHERE created_at >= :since
            GROUP BY CAST(FLOOR(EXTRACT(EPOCH FROM created_at) / 86400) AS BIGINT)
            """, nativeQuery = true)
    List<DailyCount> countStartedByDaySince(@Param("since") Instant since);

    interface SessionWithUser {
        SessionEntity getSession();
        UserEntity getUser();
    }

    interface LastSeen {
        UUID getUserId();
        Instant getLastSeenAt();
    }

    interface DailyCount {
        long getEpochDay();
        long getTotal();
    }
}
