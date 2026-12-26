package com.authlyn.modules.identity.mfa;

import java.util.UUID;

import jakarta.validation.Valid;

import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import com.authlyn.modules.identity.dto.MfaCodeRequest;
import com.authlyn.modules.identity.dto.MfaStatusResponse;
import com.authlyn.modules.identity.dto.RecoveryCodesResponse;
import com.authlyn.modules.identity.dto.TotpEnrollmentRequest;
import com.authlyn.modules.identity.dto.TotpEnrollmentResponse;

/** Two-step sign-in settings of the signed-in user (api-endpoints.md section 2.11). */
@RestController
@RequestMapping("/api/auth/mfa")
public class MfaController {

    private final MfaEnrollmentService enrollment;

    public MfaController(MfaEnrollmentService enrollment) {
        this.enrollment = enrollment;
    }

    @GetMapping
    public MfaStatusResponse status(@AuthenticationPrincipal Jwt jwt) {
        return enrollment.status(userId(jwt));
    }

    @PostMapping("/totp/enroll")
    public TotpEnrollmentResponse enroll(@AuthenticationPrincipal Jwt jwt, @Valid @RequestBody TotpEnrollmentRequest request) {
        return enrollment.enroll(userId(jwt), request.password());
    }

    @PostMapping("/totp/confirm")
    public RecoveryCodesResponse confirm(@AuthenticationPrincipal Jwt jwt, @Valid @RequestBody MfaCodeRequest request) {
        return new RecoveryCodesResponse(enrollment.confirm(userId(jwt), request.code()));
    }

    @PostMapping("/totp/disable")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void disable(@AuthenticationPrincipal Jwt jwt, @Valid @RequestBody MfaCodeRequest request) {
        enrollment.disable(userId(jwt), request.code());
    }

    @PostMapping("/recovery-codes")
    public RecoveryCodesResponse regenerateRecoveryCodes(@AuthenticationPrincipal Jwt jwt,
                                                         @Valid @RequestBody MfaCodeRequest request) {
        return new RecoveryCodesResponse(enrollment.regenerateRecoveryCodes(userId(jwt), request.code()));
    }

    private static UUID userId(Jwt jwt) {
        return UUID.fromString(jwt.getSubject());
    }
}
