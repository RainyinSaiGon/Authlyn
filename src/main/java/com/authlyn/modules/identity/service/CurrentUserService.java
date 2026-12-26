package com.authlyn.modules.identity.service;

import java.time.Instant;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import com.authlyn.modules.identity.domain.UserEntity;
import com.authlyn.modules.identity.dto.MeResponse;
import com.authlyn.modules.identity.dto.MeResponse.LinkedIdentity;
import com.authlyn.modules.identity.dto.UpdateProfileRequest;
import com.authlyn.modules.identity.repository.IdentityJpaRepository;
import com.authlyn.modules.identity.repository.UserJpaRepository;
import com.authlyn.modules.platform.service.AuditLogService;

@Service
public class CurrentUserService {

    private final UserJpaRepository userRepository;
    private final IdentityJpaRepository identityRepository;
    private final AuditLogService auditLogService;

    public CurrentUserService(UserJpaRepository userRepository,
                              IdentityJpaRepository identityRepository,
                              AuditLogService auditLogService) {
        this.userRepository = userRepository;
        this.identityRepository = identityRepository;
        this.auditLogService = auditLogService;
    }

    @Transactional(readOnly = true)
    public MeResponse getCurrentUser(UUID userId) {
        return toResponse(userRepository.findById(userId).orElseThrow(CurrentUserService::notFound));
    }

    @Transactional
    public MeResponse updateProfile(UUID userId, UpdateProfileRequest request) {
        // Saving writes every column, so without the lock this could undo a password reset that
        // commits in between.
        UserEntity user = userRepository.findByIdForUpdate(userId).orElseThrow(CurrentUserService::notFound);
        String displayName = request.displayName().isBlank() ? null : request.displayName().strip();
        if (!Objects.equals(displayName, user.getDisplayName())) {
            user.setDisplayName(displayName);
            user.setUpdatedAt(Instant.now());
            userRepository.save(user);
            auditLogService.record(userId, userId, "user.profile_updated", Map.of());
        }
        return toResponse(user);
    }

    private MeResponse toResponse(UserEntity user) {
        List<LinkedIdentity> identities = identityRepository.findByUserId(user.getId()).stream()
                .map(identity -> new LinkedIdentity(identity.getProvider(), identity.getProviderEmail()))
                .sorted(Comparator.comparing(LinkedIdentity::provider))
                .toList();
        return new MeResponse(user.getId(), user.getEmail(), user.isEmailVerified(), user.getDisplayName(),
                user.getCreatedAt(), user.getPasswordHash() != null, identities);
    }

    private static ResponseStatusException notFound() {
        return new ResponseStatusException(HttpStatus.NOT_FOUND, "User not found");
    }
}
