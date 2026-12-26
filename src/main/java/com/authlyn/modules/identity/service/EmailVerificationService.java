package com.authlyn.modules.identity.service;

import java.time.Duration;
import java.time.Instant;
import java.util.Map;
import java.util.UUID;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import com.authlyn.modules.identity.domain.EmailVerificationTokenEntity;
import com.authlyn.modules.identity.domain.UserEntity;
import com.authlyn.modules.identity.repository.EmailVerificationTokenJpaRepository;
import com.authlyn.modules.identity.repository.UserJpaRepository;
import com.authlyn.modules.platform.service.AuditLogService;
import com.authlyn.shared.mail.MailMessage;
import com.authlyn.shared.mail.MailService;
import com.authlyn.shared.security.TokenUtil;
import com.authlyn.shared.security.jwt.AuthlynJwtProperties;

/** Confirms that a user owns their email address, through a link sent to it. */
@Service
public class EmailVerificationService {

    private static final Duration RESEND_COOLDOWN = Duration.ofMinutes(1);
    private static final int MAX_EMAILS_PER_DAY = 5;

    private final UserJpaRepository userRepository;
    private final EmailVerificationTokenJpaRepository tokenRepository;
    private final MailService mailService;
    private final AuditLogService auditLogService;
    private final AuthlynJwtProperties properties;

    public EmailVerificationService(UserJpaRepository userRepository,
                                    EmailVerificationTokenJpaRepository tokenRepository,
                                    MailService mailService,
                                    AuditLogService auditLogService,
                                    AuthlynJwtProperties properties) {
        this.userRepository = userRepository;
        this.tokenRepository = tokenRepository;
        this.mailService = mailService;
        this.auditLogService = auditLogService;
        this.properties = properties;
    }

    @Transactional
    public void sendLink(UserEntity user) {
        Instant now = Instant.now();
        long validHours = properties.getEmailVerificationTokenHours();
        String token = TokenUtil.generateOpaqueToken();
        tokenRepository.save(new EmailVerificationTokenEntity(user.getId(), TokenUtil.sha256Hex(token), now,
                now.plus(Duration.ofHours(validHours))));
        mailService.send(new MailMessage(user.getEmail(), "Confirm your email for Authlyn", "verify-email",
                Map.of("token", token, "validHours", validHours)));
    }

    @Transactional
    public void resend(UUID userId) {
        UserEntity user = lockUser(userId);
        if (user.isEmailVerified()) {
            return;
        }
        if (user.getEmail().isBlank()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "This account has no email address");
        }
        Instant now = Instant.now();
        if (tokenRepository.countByUserIdAndIssuedAtAfter(userId, now.minus(RESEND_COOLDOWN)) > 0
                || tokenRepository.countByUserIdAndIssuedAtAfter(userId, now.minus(Duration.ofDays(1))) >= MAX_EMAILS_PER_DAY) {
            throw new ResponseStatusException(HttpStatus.TOO_MANY_REQUESTS, "Too many verification emails");
        }
        sendLink(user);
    }

    /**
     * The signed-in user must be the one the link was sent to. Otherwise the owner of an address
     * could be led to verify an account that someone else created with it.
     */
    @Transactional
    public void verify(UUID userId, String token) {
        UserEntity user = lockUser(userId);
        if (user.isEmailVerified()) {
            return;
        }
        Instant now = Instant.now();
        tokenRepository.findByTokenHash(TokenUtil.sha256Hex(token))
                .filter(found -> found.getUserId().equals(userId) && found.getExpiresAt().isAfter(now))
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.BAD_REQUEST, "Invalid or expired verification link"));

        user.setEmailVerified(true);
        user.setUpdatedAt(now);
        userRepository.save(user);
        tokenRepository.deleteByUserId(userId);
        auditLogService.record(userId, userId, "user.email_verified", Map.of());
    }

    /** Locked, so opening a link twice at once verifies once, and parallel resends can't beat the limit. */
    private UserEntity lockUser(UUID userId) {
        return userRepository.findByIdForUpdate(userId)
                .filter(user -> user.getDeletedAt() == null)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.UNAUTHORIZED, "User not found"));
    }
}
