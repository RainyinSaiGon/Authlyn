package com.authlyn.modules.org.service;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import com.authlyn.modules.org.domain.OrgMemberEntity;
import com.authlyn.modules.org.domain.OrgMemberRoleEntity;
import com.authlyn.modules.org.domain.OrgMemberRoleId;
import com.authlyn.modules.org.domain.RoleEntity;
import com.authlyn.modules.org.dto.AssignRoleRequest;
import com.authlyn.modules.org.dto.CreateRoleRequest;
import com.authlyn.modules.org.dto.RoleResponse;
import com.authlyn.modules.org.repository.OrgMemberJpaRepository;
import com.authlyn.modules.org.repository.OrgMemberRoleJpaRepository;
import com.authlyn.modules.org.repository.RoleJpaRepository;
import com.authlyn.modules.platform.service.AuditLogService;

@Service
@Transactional
public class RoleService {

    private final RoleJpaRepository roleRepo;
    private final OrgMemberJpaRepository memberRepo;
    private final OrgMemberRoleJpaRepository memberRoleRepo;
    private final AuditLogService auditLogService;

    public RoleService(RoleJpaRepository roleRepo, OrgMemberJpaRepository memberRepo, OrgMemberRoleJpaRepository memberRoleRepo,
                       AuditLogService auditLogService) {
        this.roleRepo = roleRepo;
        this.memberRepo = memberRepo;
        this.memberRoleRepo = memberRoleRepo;
        this.auditLogService = auditLogService;
    }

    public RoleResponse createRole(UUID orgId, CreateRoleRequest request, UUID requestingUserId) {
        memberRepo.findByOrgIdAndUserId(orgId, requestingUserId)
                .filter(m -> "admin".equals(m.getStatus()))
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.FORBIDDEN, "Not an admin of this organization"));

        if (roleRepo.findByOrgIdAndKey(orgId, request.key()).isPresent()) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Role key already exists in this organization");
        }

        RoleEntity role = new RoleEntity();
        role.setId(UUID.randomUUID());
        role.setOrgId(orgId);
        role.setKey(request.key());
        role.setName(request.name());
        role.setDescription(request.description());
        role.setSystemRole(false);
        role.setCreatedAt(Instant.now());
        roleRepo.save(role);
        auditLogService.recordInOrganization(orgId, requestingUserId, null, "role.created",
                Map.of("role", role.getKey()));

        return toRoleResponse(role);
    }

    public List<RoleResponse> listRoles(UUID orgId, UUID requestingUserId) {
        memberRepo.findByOrgIdAndUserId(orgId, requestingUserId)
                .filter(m -> "active".equals(m.getStatus()) || "admin".equals(m.getStatus()))
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Organization not found"));

        return roleRepo.findByOrgId(orgId).stream()
                .map(this::toRoleResponse)
                .toList();
    }

    public void assignRole(UUID orgId, UUID memberId, AssignRoleRequest request, UUID requestingUserId) {
        memberRepo.findByOrgIdAndUserId(orgId, requestingUserId)
                .filter(m -> "admin".equals(m.getStatus()))
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.FORBIDDEN, "Not an admin of this organization"));

        OrgMemberEntity member = memberRepo.findById(memberId)
                .filter(m -> orgId.equals(m.getOrgId()))
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Member not found in this organization"));

        RoleEntity role = roleRepo.findById(request.roleId())
                .filter(r -> orgId.equals(r.getOrgId()))
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Role not found in this organization"));

        OrgMemberRoleId compositeId = new OrgMemberRoleId(memberId, role.getId());
        if (memberRoleRepo.existsById(compositeId)) {
            return;
        }

        OrgMemberRoleEntity assignment = new OrgMemberRoleEntity();
        assignment.setId(compositeId);
        assignment.setGrantedAt(Instant.now());
        memberRoleRepo.save(assignment);
        auditLogService.recordInOrganization(orgId, requestingUserId, member.getUserId(), "role.assigned",
                Map.of("role", role.getKey()));
    }

    public void revokeRole(UUID orgId, UUID memberId, UUID roleId, UUID requestingUserId) {
        memberRepo.findByOrgIdAndUserId(orgId, requestingUserId)
                .filter(m -> "admin".equals(m.getStatus()))
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.FORBIDDEN, "Not an admin of this organization"));

        // Both ids come from the URL: confirm they belong to this org, or an admin of one org
        // could strip roles from members of any other org.
        OrgMemberEntity member = memberRepo.findById(memberId)
                .filter(m -> orgId.equals(m.getOrgId()))
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Member not found in this organization"));

        RoleEntity role = roleRepo.findById(roleId)
                .filter(r -> orgId.equals(r.getOrgId()))
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Role not found in this organization"));

        if (memberRoleRepo.deleteByIdOrgMemberIdAndIdRoleId(memberId, roleId) > 0) {
            auditLogService.recordInOrganization(orgId, requestingUserId, member.getUserId(), "role.revoked",
                    Map.of("role", role.getKey()));
        }
    }

    private RoleResponse toRoleResponse(RoleEntity role) {
        return new RoleResponse(
                role.getId(),
                role.getOrgId(),
                role.getKey(),
                role.getName(),
                role.getDescription(),
                role.isSystemRole(),
                role.getCreatedAt()
        );
    }
}
