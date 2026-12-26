package com.authlyn.modules.admin.service;

import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.authlyn.modules.admin.dto.AdminAuditEventResponse;
import com.authlyn.modules.admin.dto.AdminOrganizationRef;
import com.authlyn.modules.admin.dto.AdminOrganizationResponse;
import com.authlyn.modules.admin.dto.AdminPageResponse;
import com.authlyn.modules.admin.dto.AdminRoleResponse;
import com.authlyn.modules.admin.dto.AdminUserRef;
import com.authlyn.modules.admin.repository.AdminDirectoryRepository;

/** Read-only lists of organizations, roles and audit events for the admin console. */
@Service
@Transactional(readOnly = true)
public class AdminDirectoryService {

    private final AdminDirectoryRepository directoryRepository;

    public AdminDirectoryService(AdminDirectoryRepository directoryRepository) {
        this.directoryRepository = directoryRepository;
    }

    public AdminPageResponse<AdminOrganizationResponse> listOrganizations(int page, int size) {
        var rows = directoryRepository.findOrganizations(PageRequest.of(page, size));
        return AdminPageResponse.of(rows, rows.stream()
                .map(row -> new AdminOrganizationResponse(row.getOrganization().getId(),
                        row.getOrganization().getName(), row.getOrganization().getSlug(),
                        row.getOrganization().getCreatedAt(), row.getMembers(), row.getRoles()))
                .toList());
    }

    public AdminPageResponse<AdminRoleResponse> listRoles(int page, int size) {
        var rows = directoryRepository.findRoles(PageRequest.of(page, size));
        return AdminPageResponse.of(rows, rows.stream()
                .map(row -> new AdminRoleResponse(row.getRole().getId(), row.getRole().getKey(),
                        row.getRole().getName(), row.getRole().getDescription(), row.getRole().isSystemRole(),
                        AdminOrganizationRef.of(row.getOrganization()), row.getAssignments(),
                        row.getRole().getCreatedAt()))
                .toList());
    }

    public AdminPageResponse<AdminAuditEventResponse> listAuditEvents(String eventType, String query, int page, int size) {
        var rows = directoryRepository.findAuditEvents(eventType == null ? "" : eventType,
                LikePattern.containing(query), PageRequest.of(page, size));
        return AdminPageResponse.of(rows, rows.stream()
                .map(row -> new AdminAuditEventResponse(row.getEvent().getId(), row.getEvent().getEventType(),
                        AdminUserRef.of(row.getActor()), AdminUserRef.of(row.getTarget()),
                        AdminOrganizationRef.of(row.getOrganization()), row.getEvent().getDetails(),
                        row.getEvent().getCreatedAt()))
                .toList());
    }
}
