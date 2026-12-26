package com.authlyn.modules.admin.dto;

import java.util.UUID;

public record AdminOrganizationMembership(UUID id, String name, String slug, String membership) {}
