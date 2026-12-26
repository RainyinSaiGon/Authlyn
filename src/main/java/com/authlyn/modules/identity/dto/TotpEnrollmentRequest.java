package com.authlyn.modules.identity.dto;

import jakarta.validation.constraints.Size;

/** The password is needed when the account has one. */
public record TotpEnrollmentRequest(@Size(max = 128) String password) {}
