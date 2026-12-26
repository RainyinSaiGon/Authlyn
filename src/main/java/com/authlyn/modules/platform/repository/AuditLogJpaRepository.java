package com.authlyn.modules.platform.repository;

import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;

import com.authlyn.modules.platform.domain.AuditLogEntity;

public interface AuditLogJpaRepository extends JpaRepository<AuditLogEntity, UUID> {
}
