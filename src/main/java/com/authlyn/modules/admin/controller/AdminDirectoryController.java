package com.authlyn.modules.admin.controller;

import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import com.authlyn.modules.admin.dto.AdminAuditEventResponse;
import com.authlyn.modules.admin.dto.AdminOrganizationResponse;
import com.authlyn.modules.admin.dto.AdminPageResponse;
import com.authlyn.modules.admin.dto.AdminRoleResponse;
import com.authlyn.modules.admin.service.AdminDirectoryService;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;

@RestController
@RequestMapping("/api/admin")
@PreAuthorize("hasAuthority('SCOPE_admin')")
public class AdminDirectoryController {

    private final AdminDirectoryService adminDirectoryService;

    public AdminDirectoryController(AdminDirectoryService adminDirectoryService) {
        this.adminDirectoryService = adminDirectoryService;
    }

    @GetMapping("/organizations")
    public AdminPageResponse<AdminOrganizationResponse> listOrganizations(
            @RequestParam(defaultValue = "0") @Min(0) int page,
            @RequestParam(defaultValue = "20") @Min(1) @Max(100) int size) {
        return adminDirectoryService.listOrganizations(page, size);
    }

    @GetMapping("/roles")
    public AdminPageResponse<AdminRoleResponse> listRoles(
            @RequestParam(defaultValue = "0") @Min(0) int page,
            @RequestParam(defaultValue = "20") @Min(1) @Max(100) int size) {
        return adminDirectoryService.listRoles(page, size);
    }

    @GetMapping("/audit-log")
    public AdminPageResponse<AdminAuditEventResponse> listAuditEvents(
            @RequestParam(required = false) String event,
            @RequestParam(required = false) String q,
            @RequestParam(defaultValue = "0") @Min(0) int page,
            @RequestParam(defaultValue = "20") @Min(1) @Max(100) int size) {
        return adminDirectoryService.listAuditEvents(event, q, page, size);
    }
}
