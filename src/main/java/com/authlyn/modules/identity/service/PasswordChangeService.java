package com.authlyn.modules.identity.service;

import java.time.Instant;
import java.util.Map;
import java.util.UUID;

import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import com.authlyn.modules.identity.domain.UserEntity;
import com.authlyn.modules.identity.dto.PasswordChangeRequest;
import com.authlyn.modules.identity.repository.PasswordResetTokenJpaRepository;
import com.authlyn.modules.identity.repository.UserJpaRepository;
import com.authlyn.modules.platform.service.AuditLogService;
import com.authlyn.shared.mail.MailMessage;
import com.authlyn.shared.mail.MailService;
import com.authlyn.shared.ratelimit.LoginAttemptLimiter;

/** Changes the password of a signed-in user who knows the current one. */
@Service
public class PasswordChangeService {

    private static final String REASON = "password_changed";

    private final UserJpaRepository userRepository;
    private final PasswordResetTokenJpaRepository passwordResetTokenRepository;
    private final PasswordEncoder passwordEncoder;
    private final LogoutService logoutService;
    private final LoginAttemptLimiter attemptLimiter;
    private final MailService mailService;
    private final AuditLogService auditLogService;

    public PasswordChangeService(UserJpaRepository userRepository,
                                 PasswordResetTokenJpaRepository passwordResetTokenRepository,
                                 PasswordEncoder passwordEncoder,
                                 LogoutService logoutService,
                                 LoginAttemptLimiter attemptLimiter,
                                 MailService mailService,
                                 AuditLogService auditLogService) {
        this.userRepository = userRepository;
        this.passwordResetTokenRepository = passwordResetTokenRepository;
        this.passwordEncoder = passwordEncoder;
        this.logoutService = logoutService;
        this.attemptLimiter = attemptLimiter;
        this.mailService = mailService;
        this.auditLogService = auditLogService;
    }

    @Transactional
    public void change(UUID userId, UUID currentSessionId, PasswordChangeRequest request) {
        // Someone holding a stolen session must not be able to guess the password.
        if (attemptLimiter.isBlocked("password-change:" + userId)) {
            throw new ResponseStatusException(HttpStatus.TOO_MANY_REQUESTS, "Too many attempts");
        }

        UserEntity user = userRepository.findByIdForUpdate(userId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "User not found"));
        if (user.getPasswordHash() == null) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "This account has no password");
        }
        // Not 401: that means the access token is bad, and clients answer it by refreshing.
        if (!passwordEncoder.matches(request.currentPassword(), user.getPasswordHash())) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Current password is wrong");
        }
        if (request.newPassword().equals(request.currentPassword())) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "The new password must be different");
        }

        Instant now = Instant.now();
        user.setPasswordHash(passwordEncoder.encode(request.newPassword()));
        user.setUpdatedAt(now);
        // Flushed before the bulk updates below.
        userRepository.saveAndFlush(user);

        passwordResetTokenRepository.revokeAllByUserId(userId, now, REASON);
        logoutService.logoutOthers(userId, currentSessionId, REASON);
        auditLogService.record(userId, userId, "user.password_changed", Map.of());
        if (!user.getEmail().isBlank()) {
            mailService.send(new MailMessage(user.getEmail(), "Your Authlyn password was changed", "password-changed", Map.of()));
        }
    }
}
