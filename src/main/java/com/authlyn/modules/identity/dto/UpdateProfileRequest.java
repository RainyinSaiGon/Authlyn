package com.authlyn.modules.identity.dto;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/** A blank name removes it. */
public record UpdateProfileRequest(@NotNull @Size(max = 120) String displayName) {}
