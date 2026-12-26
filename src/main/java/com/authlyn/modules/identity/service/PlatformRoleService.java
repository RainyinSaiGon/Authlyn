package com.authlyn.modules.identity.service;

import java.time.Instant;
import java.util.Collection;
import java.util.Locale;
import java.util.Map;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.authlyn.modules.identity.domain.PlatformRole;
import com.authlyn.modules.identity.domain.UserEntity;
import com.authlyn.modules.identity.repository.UserJpaRepository;
import com.authlyn.modules.platform.service.AuditLogService;

@Service
public class PlatformRoleService {

    private static final Logger log = LoggerFactory.getLogger(PlatformRoleService.class);

    private final UserJpaRepository userRepository;
    private final AuditLogService auditLogService;

    public PlatformRoleService(UserJpaRepository userRepository,
                               AuditLogService auditLogService) {
        this.userRepository = userRepository;
        this.auditLogService = auditLogService;
    }

    /**
     * Promotes the listed users to platform admin. Users whose email is not verified are skipped:
     * anyone can sign up with an address they do not own, so the address alone proves nothing.
     */
    @Transactional
    public void bootstrapAdmins(Collection<String> emails) {
        for (String email : emails) {
            UserEntity user = userRepository.findByEmail(email.strip().toLowerCase(Locale.ROOT)).orElse(null);
            if (user == null || user.getDeletedAt() != null || !user.isEmailVerified()) {
                log.warn("Skipped a bootstrap admin email: no active account with that verified email");
                continue;
            }
            if (user.getPlatformRole() == PlatformRole.ADMIN) {
                continue;
            }
            user.setPlatformRole(PlatformRole.ADMIN);
            user.setUpdatedAt(Instant.now());
            userRepository.save(user);
            auditLogService.record(null, user.getId(), "user.platform_admin_granted", Map.of());
            log.info("Promoted user {} to platform admin", user.getId());
        }
    }
}
