package com.authlyn.modules.identity.dto;

import com.authlyn.shared.validation.StrongPassword;
import jakarta.validation.constraints.NotBlank;

public record PasswordChangeRequest(
        @NotBlank String currentPassword,
        @NotBlank @StrongPassword String newPassword
) {}
