package com.authlyn.modules.platform.service;

import java.util.Map;
import java.util.UUID;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import com.authlyn.modules.platform.domain.AuditLogEntity;
import com.authlyn.modules.platform.repository.AuditLogJpaRepository;

@Service
public class AuditLogService {

    private final AuditLogJpaRepository auditLogRepository;

    public AuditLogService(AuditLogJpaRepository auditLogRepository) {
        this.auditLogRepository = auditLogRepository;
    }

    /**
     * Records an event in the caller's transaction, so the action and its audit row commit or
     * fail together. Never put secrets or tokens in {@code details}.
     */
    @Transactional(propagation = Propagation.MANDATORY)
    public void record(UUID actorUserId, UUID targetUserId, String eventType, Map<String, String> details) {
        auditLogRepository.save(new AuditLogEntity(actorUserId, targetUserId, eventType, details));
    }
}
