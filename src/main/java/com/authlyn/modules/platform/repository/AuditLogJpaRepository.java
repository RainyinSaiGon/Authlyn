package com.authlyn.modules.platform.repository;

import java.util.Collection;
import java.util.List;
import java.util.UUID;

import org.springframework.data.domain.Limit;
import org.springframework.data.jpa.repository.JpaRepository;

import com.authlyn.modules.platform.domain.AuditLogEntity;

public interface AuditLogJpaRepository extends JpaRepository<AuditLogEntity, UUID> {

    List<AuditLogEntity> findByTargetUserIdAndEventTypeInOrderByCreatedAtDesc(
            UUID targetUserId, Collection<String> eventTypes, Limit limit);
}
