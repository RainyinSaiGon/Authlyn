package com.authlyn.modules.identity.repository;

import java.time.Instant;
import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import com.authlyn.modules.identity.domain.RecoveryCodeEntity;

public interface RecoveryCodeJpaRepository extends JpaRepository<RecoveryCodeEntity, UUID> {

    long countByUserIdAndUsedAtIsNull(UUID userId);

    /** Returns 0 when the user has no such code, or used it before. */
    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("""
            UPDATE RecoveryCodeEntity c SET c.usedAt = :now
            WHERE c.userId = :userId AND c.codeHash = :codeHash AND c.usedAt IS NULL""")
    int markUsed(@Param("userId") UUID userId, @Param("codeHash") String codeHash, @Param("now") Instant now);

    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("DELETE FROM RecoveryCodeEntity c WHERE c.userId = :userId")
    void deleteAllOf(@Param("userId") UUID userId);
}
