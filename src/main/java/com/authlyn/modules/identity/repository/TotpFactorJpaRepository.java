package com.authlyn.modules.identity.repository;

import java.util.Optional;
import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import com.authlyn.modules.identity.domain.TotpFactorEntity;

public interface TotpFactorJpaRepository extends JpaRepository<TotpFactorEntity, UUID> {

    Optional<TotpFactorEntity> findByUserIdAndConfirmedAtIsNotNull(UUID userId);

    boolean existsByUserIdAndConfirmedAtIsNotNull(UUID userId);

    /** Returns 0 when a code of this step or a later one was accepted before, also by a request at the same moment. */
    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("""
            UPDATE TotpFactorEntity f SET f.lastUsedStep = :step
            WHERE f.userId = :userId AND (f.lastUsedStep IS NULL OR f.lastUsedStep < :step)""")
    int markStepUsed(@Param("userId") UUID userId, @Param("step") long step);
}
