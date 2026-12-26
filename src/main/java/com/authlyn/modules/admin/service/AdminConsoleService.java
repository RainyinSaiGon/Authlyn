package com.authlyn.modules.admin.service;

import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.stream.Collectors;

import org.springframework.data.domain.Limit;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import com.authlyn.modules.admin.dto.AdminApiKeyResponse;
import com.authlyn.modules.admin.dto.AdminOrganizationMembership;
import com.authlyn.modules.admin.dto.AdminPageResponse;
import com.authlyn.modules.admin.dto.AdminSessionResponse;
import com.authlyn.modules.admin.dto.AdminStatsResponse;
import com.authlyn.modules.admin.dto.AdminUserDetailResponse;
import com.authlyn.modules.admin.dto.AdminUserSummaryResponse;
import com.authlyn.modules.apikey.ApiKeyJpaRepository;
import com.authlyn.modules.apikey.ApiKeyService;
import com.authlyn.modules.identity.domain.IdentityEntity;
import com.authlyn.modules.identity.domain.PlatformRole;
import com.authlyn.modules.identity.domain.UserEntity;
import com.authlyn.modules.identity.mfa.MfaEnrollmentService;
import com.authlyn.modules.identity.repository.IdentityJpaRepository;
import com.authlyn.modules.identity.repository.SessionJpaRepository;
import com.authlyn.modules.identity.repository.SessionJpaRepository.DailyCount;
import com.authlyn.modules.identity.repository.SessionJpaRepository.LastSeen;
import com.authlyn.modules.identity.repository.UserJpaRepository;
import com.authlyn.modules.identity.service.LogoutService;
import com.authlyn.modules.org.repository.OrgMemberJpaRepository;
import com.authlyn.modules.org.repository.OrgMemberJpaRepository.Membership;
import com.authlyn.modules.org.repository.OrganizationJpaRepository;
import com.authlyn.modules.platform.service.AuditLogService;

import jakarta.persistence.criteria.Predicate;

/** Read models and actions behind the admin console. Callers must already be platform admins. */
@Service
public class AdminConsoleService {

    private static final int RECENT_SIGN_INS = 5;

    private final UserJpaRepository userRepository;
    private final SessionJpaRepository sessionRepository;
    private final IdentityJpaRepository identityRepository;
    private final OrganizationJpaRepository organizationRepository;
    private final OrgMemberJpaRepository orgMemberRepository;
    private final LogoutService logoutService;
    private final MfaEnrollmentService mfaEnrollmentService;
    private final ApiKeyJpaRepository apiKeyRepository;
    private final ApiKeyService apiKeyService;
    private final AuditLogService auditLogService;

    public AdminConsoleService(UserJpaRepository userRepository,
                               SessionJpaRepository sessionRepository,
                               IdentityJpaRepository identityRepository,
                               OrganizationJpaRepository organizationRepository,
                               OrgMemberJpaRepository orgMemberRepository,
                               LogoutService logoutService,
                               MfaEnrollmentService mfaEnrollmentService,
                               ApiKeyJpaRepository apiKeyRepository,
                               ApiKeyService apiKeyService,
                               AuditLogService auditLogService) {
        this.userRepository = userRepository;
        this.sessionRepository = sessionRepository;
        this.identityRepository = identityRepository;
        this.organizationRepository = organizationRepository;
        this.orgMemberRepository = orgMemberRepository;
        this.logoutService = logoutService;
        this.mfaEnrollmentService = mfaEnrollmentService;
        this.apiKeyRepository = apiKeyRepository;
        this.apiKeyService = apiKeyService;
        this.auditLogService = auditLogService;
    }

    @Transactional(readOnly = true)
    public AdminStatsResponse stats(int days) {
        Instant now = Instant.now();
        List<AdminStatsResponse.RecentSignIn> recent = sessionRepository.findNewestWithUser(Limit.of(RECENT_SIGN_INS))
                .stream()
                .map(row -> new AdminStatsResponse.RecentSignIn(row.getSession().getId(), row.getUser().getId(),
                        row.getUser().getEmail(), row.getUser().getDisplayName(), row.getSession().getCreatedAt()))
                .toList();
        return new AdminStatsResponse(
                userRepository.countByDeletedAtIsNull(),
                userRepository.countByDeletedAtIsNullAndCreatedAtAfter(now.minus(Duration.ofDays(7))),
                organizationRepository.countByDeletedAtIsNull(),
                sessionRepository.findActiveWithUser(now, PageRequest.of(0, 1)).getTotalElements(),
                sessionRepository.countByCreatedAtAfter(now.minus(Duration.ofHours(24))),
                signInsByDay(LocalDate.ofInstant(now, ZoneOffset.UTC), days),
                recent);
    }

    private List<AdminStatsResponse.DailySignIns> signInsByDay(LocalDate today, int days) {
        LocalDate first = today.minusDays(days - 1L);
        Map<Long, Long> counts = sessionRepository
                .countStartedByDaySince(first.atStartOfDay(ZoneOffset.UTC).toInstant())
                .stream()
                .collect(Collectors.toMap(DailyCount::getEpochDay, DailyCount::getTotal));
        return first.datesUntil(today.plusDays(1))
                .map(day -> new AdminStatsResponse.DailySignIns(day, counts.getOrDefault(day.toEpochDay(), 0L)))
                .toList();
    }

    @Transactional(readOnly = true)
    public AdminPageResponse<AdminUserSummaryResponse> listUsers(String query, PlatformRole role, int page, int size) {
        Page<UserEntity> users = userRepository.findAll(matching(query, role),
                PageRequest.of(page, size, Sort.by(Sort.Order.desc("createdAt"), Sort.Order.asc("id"))));
        List<UUID> ids = users.map(UserEntity::getId).getContent();
        Map<UUID, Instant> lastSeen = lastSeen(ids);
        Map<UUID, List<AdminOrganizationMembership>> organizations = organizations(ids);
        return AdminPageResponse.of(users, users.stream()
                .map(user -> new AdminUserSummaryResponse(user.getId(), user.getEmail(), user.isEmailVerified(),
                        user.getDisplayName(), user.getPlatformRole(), user.getCreatedAt(),
                        lastSeen.get(user.getId()), organizations.getOrDefault(user.getId(), List.of())))
                .toList());
    }

    private static Specification<UserEntity> matching(String query, PlatformRole role) {
        return (user, criteria, builder) -> {
            List<Predicate> all = new ArrayList<>();
            all.add(builder.isNull(user.get("deletedAt")));
            if (role != null) {
                all.add(builder.equal(user.get("platformRole"), role));
            }
            if (query != null && !query.isBlank()) {
                String text = query.strip();
                String pattern = LikePattern.containing(text);
                List<Predicate> any = new ArrayList<>();
                any.add(builder.like(builder.lower(user.get("email")), pattern, LikePattern.ESCAPE));
                any.add(builder.like(builder.lower(user.get("displayName")), pattern, LikePattern.ESCAPE));
                parseUuid(text).ifPresent(id -> any.add(builder.equal(user.get("id"), id)));
                all.add(builder.or(any.toArray(Predicate[]::new)));
            }
            return builder.and(all.toArray(Predicate[]::new));
        };
    }

    private static Optional<UUID> parseUuid(String text) {
        try {
            return Optional.of(UUID.fromString(text));
        } catch (IllegalArgumentException notAnId) {
            return Optional.empty();
        }
    }

    @Transactional(readOnly = true)
    public AdminUserDetailResponse getUser(UUID userId) {
        UserEntity user = userRepository.findById(userId)
                .filter(u -> u.getDeletedAt() == null)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "User not found"));

        List<String> signInMethods = new ArrayList<>();
        if (user.getPasswordHash() != null) {
            signInMethods.add("password");
        }
        identityRepository.findByUserId(userId).stream()
                .map(IdentityEntity::getProvider).distinct().sorted().forEach(signInMethods::add);

        List<AdminSessionResponse> sessions = sessionRepository.findActiveByUserId(userId, Instant.now()).stream()
                .map(session -> AdminSessionResponse.of(session, user))
                .toList();

        List<UUID> ids = List.of(userId);
        return new AdminUserDetailResponse(user.getId(), user.getEmail(), user.isEmailVerified(),
                user.getDisplayName(), user.getPlatformRole(), user.getCreatedAt(), lastSeen(ids).get(userId),
                organizations(ids).getOrDefault(userId, List.of()), signInMethods,
                mfaEnrollmentService.status(userId).enabled(), sessions);
    }

    @Transactional(readOnly = true)
    public AdminPageResponse<AdminSessionResponse> listActiveSessions(int page, int size) {
        var sessions = sessionRepository.findActiveWithUser(Instant.now(), PageRequest.of(page, size));
        return AdminPageResponse.of(sessions, sessions.stream()
                .map(row -> AdminSessionResponse.of(row.getSession(), row.getUser()))
                .toList());
    }

    @Transactional
    public void revokeSession(UUID actingAdminId, UUID sessionId) {
        logoutService.revokeAsAdmin(sessionId).ifPresent(session -> auditLogService.record(
                actingAdminId, session.getUserId(), "session.admin_revoked",
                Map.of("sessionId", sessionId.toString())));
    }

    @Transactional
    public void turnOffTwoStepSignIn(UUID actingAdminId, UUID userId) {
        mfaEnrollmentService.disableAsAdmin(actingAdminId, userId);
    }

    @Transactional(readOnly = true)
    public AdminPageResponse<AdminApiKeyResponse> listApiKeys(int page, int size) {
        var keys = apiKeyRepository.findAllWithOwner(PageRequest.of(page, size));
        return AdminPageResponse.of(keys, keys.stream()
                .map(row -> AdminApiKeyResponse.of(row.getApiKey(), row.getOwner()))
                .toList());
    }

    @Transactional
    public void revokeApiKey(UUID actingAdminId, UUID keyId) {
        apiKeyService.revokeAsAdmin(actingAdminId, keyId);
    }

    private Map<UUID, Instant> lastSeen(Collection<UUID> userIds) {
        return sessionRepository.findLastSeenByUserIds(userIds).stream()
                .collect(Collectors.toMap(LastSeen::getUserId, LastSeen::getLastSeenAt));
    }

    private Map<UUID, List<AdminOrganizationMembership>> organizations(Collection<UUID> userIds) {
        return orgMemberRepository.findMembershipsByUserIds(userIds).stream()
                .collect(Collectors.groupingBy(Membership::getUserId, Collectors.mapping(
                        m -> new AdminOrganizationMembership(m.getOrgId(), m.getName(), m.getSlug(), m.getStatus()),
                        Collectors.toList())));
    }
}
