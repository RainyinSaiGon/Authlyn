package com.authlyn.modules.apikey;

import java.time.Duration;
import java.time.Instant;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import com.authlyn.modules.identity.domain.UserEntity;
import com.authlyn.modules.identity.repository.UserJpaRepository;
import com.authlyn.modules.platform.service.AuditLogService;
import com.authlyn.shared.mail.MailMessage;
import com.authlyn.shared.mail.MailService;
import com.authlyn.shared.security.TokenUtil;

@Service
public class ApiKeyService {

    /** Marks a key, so people and secret scanners recognise one. */
    static final String KEY_PREFIX = "ak_";
    static final int MAX_KEYS = 20;
    private static final int KEY_BYTES = 24;
    private static final int SHOWN_CHARACTERS = KEY_PREFIX.length() + 8;
    /** A busy script must not write to the database on every request. */
    private static final Duration LAST_USED_PRECISION = Duration.ofMinutes(1);

    private final ApiKeyJpaRepository keys;
    private final UserJpaRepository users;
    private final AuditLogService auditLogService;
    private final MailService mailService;

    ApiKeyService(ApiKeyJpaRepository keys, UserJpaRepository users, AuditLogService auditLogService,
                  MailService mailService) {
        this.keys = keys;
        this.users = users;
        this.auditLogService = auditLogService;
        this.mailService = mailService;
    }

    @Transactional(readOnly = true)
    public List<ApiKeyResponse> list(UUID userId) {
        return keys.findByUserIdAndRevokedAtIsNullOrderByCreatedAtDesc(userId).stream().map(ApiKeyResponse::of).toList();
    }

    @Transactional
    public CreatedApiKeyResponse create(UUID userId, CreateApiKeyRequest request) {
        // Locked, so requests at the same moment can't pass the limit together.
        UserEntity user = users.findByIdForUpdate(userId)
                .filter(u -> u.getDeletedAt() == null)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "User not found"));
        if (keys.countByUserIdAndRevokedAtIsNull(userId) >= MAX_KEYS) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Too many API keys");
        }
        // 192 random bits, so an unsalted fast hash is enough.
        String key = KEY_PREFIX + HexFormat.of().formatHex(TokenUtil.randomBytes(KEY_BYTES));
        Instant now = Instant.now();
        ApiKeyEntity saved = keys.save(new ApiKeyEntity(userId, request.name().strip(), key.substring(0, SHOWN_CHARACTERS),
                TokenUtil.sha256Hex(key), request.scopes().stream().sorted().toList(), now,
                request.expiresInDays() == null ? null : now.plus(Duration.ofDays(request.expiresInDays()))));
        audit(userId, saved, "api_key.created");
        if (!user.getEmail().isBlank()) {
            mailService.send(new MailMessage(user.getEmail(), "A new API key for your Authlyn account", "api-key-created",
                    Map.of("name", saved.getName())));
        }
        return new CreatedApiKeyResponse(ApiKeyResponse.of(saved), key);
    }

    /** The key stops working at once. */
    @Transactional
    public void revoke(UUID userId, UUID keyId) {
        ApiKeyEntity key = keys.findByIdAndUserIdAndRevokedAtIsNull(keyId, userId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "API key not found"));
        if (keys.revoke(keyId, Instant.now()) == 1) {
            audit(userId, key, "api_key.revoked");
        }
    }

    /** Does nothing when the key was revoked before. */
    @Transactional
    public void revokeAsAdmin(UUID actingAdminId, UUID keyId) {
        ApiKeyEntity key = keys.findById(keyId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "API key not found"));
        if (keys.revoke(keyId, Instant.now()) == 1) {
            audit(actingAdminId, key, "api_key.admin_revoked");
        }
    }

    /** Whose key this is and what it may do, or empty when it doesn't work (any more). */
    @Transactional
    Optional<ApiKeyEntity> use(String key) {
        Instant now = Instant.now();
        Optional<ApiKeyEntity> found = keys.findUsable(TokenUtil.sha256Hex(key), now);
        found.filter(k -> k.getLastUsedAt() == null || k.getLastUsedAt().isBefore(now.minus(LAST_USED_PRECISION)))
                .ifPresent(k -> keys.markUsed(k.getId(), now));
        return found;
    }

    private void audit(UUID actorId, ApiKeyEntity key, String event) {
        auditLogService.record(actorId, key.getUserId(), event, Map.of("name", key.getName(), "prefix", key.getKeyPrefix()));
    }
}
