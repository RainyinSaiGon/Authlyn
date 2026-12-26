package com.authlyn.modules.identity.dto;

/** The secret for typing by hand, and the same secret as the text of a QR code. */
public record TotpEnrollmentResponse(String secret, String otpauthUri) {}
