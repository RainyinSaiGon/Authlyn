package com.authlyn.modules.apikey;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import com.authlyn.modules.identity.domain.UserEntity;

public interface ApiKeyJpaRepository extends JpaRepository<ApiKeyEntity, UUID> {

    /** Expired keys included, so their owner can see why a script stopped working. */
    List<ApiKeyEntity> findByUserIdAndRevokedAtIsNullOrderByCreatedAtDesc(UUID userId);

    Optional<ApiKeyEntity> findByIdAndUserIdAndRevokedAtIsNull(UUID id, UUID userId);

    long countByUserIdAndRevokedAtIsNull(UUID userId);

    @Query("""
            SELECT k FROM ApiKeyEntity k JOIN UserEntity u ON u.id = k.userId
            WHERE k.keyHash = :keyHash AND k.revokedAt IS NULL AND (k.expiresAt IS NULL OR k.expiresAt > :now)
            AND u.deletedAt IS NULL""")
    Optional<ApiKeyEntity> findUsable(@Param("keyHash") String keyHash, @Param("now") Instant now);

    /** Everyone's keys, for the admin console. Expired keys included. */
    @Query("""
            SELECT k AS apiKey, u AS owner FROM ApiKeyEntity k JOIN UserEntity u ON u.id = k.userId
            WHERE k.revokedAt IS NULL AND u.deletedAt IS NULL ORDER BY k.createdAt DESC, k.id""")
    Page<KeyWithOwner> findAllWithOwner(Pageable pageable);

    interface KeyWithOwner {
        ApiKeyEntity getApiKey();
        UserEntity getOwner();
    }

    @Modifying
    @Query("UPDATE ApiKeyEntity k SET k.lastUsedAt = :now WHERE k.id = :id")
    void markUsed(@Param("id") UUID id, @Param("now") Instant now);

    /** Returns 0 when it was revoked before, also by a request at the same moment. */
    @Modifying
    @Query("UPDATE ApiKeyEntity k SET k.revokedAt = :now WHERE k.id = :id AND k.revokedAt IS NULL")
    int revoke(@Param("id") UUID id, @Param("now") Instant now);
}
