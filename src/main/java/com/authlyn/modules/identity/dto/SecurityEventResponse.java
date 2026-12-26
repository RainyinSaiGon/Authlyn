package com.authlyn.modules.identity.dto;

import java.time.Instant;
import java.util.UUID;

/** Something that happened to the caller's account. {@code userAgent} is only set for sign-ins. */
public record SecurityEventResponse(UUID id, String eventType, String userAgent, Instant createdAt) {}
