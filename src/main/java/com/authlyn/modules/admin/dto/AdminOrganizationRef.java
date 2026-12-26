package com.authlyn.modules.admin.dto;

import java.util.UUID;

import com.authlyn.modules.org.domain.OrganizationEntity;

public record AdminOrganizationRef(UUID id, String name) {

    public static AdminOrganizationRef of(OrganizationEntity organization) {
        return organization == null ? null : new AdminOrganizationRef(organization.getId(), organization.getName());
    }
}
