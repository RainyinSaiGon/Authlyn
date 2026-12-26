package com.authlyn.modules.admin.repository;

import java.util.UUID;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;
import org.springframework.data.repository.query.Param;

import com.authlyn.modules.identity.domain.UserEntity;
import com.authlyn.modules.org.domain.OrganizationEntity;
import com.authlyn.modules.org.domain.RoleEntity;
import com.authlyn.modules.platform.domain.AuditLogEntity;

/** Read-only admin console queries that join tables owned by several modules. */
public interface AdminDirectoryRepository extends Repository<OrganizationEntity, UUID> {

    @Query("""
            SELECT o AS organization,
                   (SELECT COUNT(m) FROM OrgMemberEntity m
                    WHERE m.orgId = o.id AND m.status IN ('active', 'admin')) AS members,
                   (SELECT COUNT(r) FROM RoleEntity r WHERE r.orgId = o.id) AS roles
            FROM OrganizationEntity o
            WHERE o.deletedAt IS NULL
            ORDER BY LOWER(o.name), o.id
            """)
    Page<OrganizationRow> findOrganizations(Pageable pageable);

    @Query("""
            SELECT r AS role, o AS organization,
                   (SELECT COUNT(a) FROM OrgMemberRoleEntity a WHERE a.id.roleId = r.id) AS assignments
            FROM RoleEntity r JOIN OrganizationEntity o ON o.id = r.orgId
            WHERE o.deletedAt IS NULL
            ORDER BY LOWER(o.name), o.id, LOWER(r.name), r.id
            """)
    Page<RoleRow> findRoles(Pageable pageable);

    /** {@code eventType} is "" for any. {@code userPattern} is an escaped, lower-case LIKE pattern, or "%" for any. */
    @Query("""
            SELECT a AS event, actor AS actor, target AS target, o AS organization
            FROM AuditLogEntity a
            LEFT JOIN UserEntity actor ON actor.id = a.actorUserId
            LEFT JOIN UserEntity target ON target.id = a.targetUserId
            LEFT JOIN OrganizationEntity o ON o.id = a.orgId
            WHERE (:eventType = '' OR a.eventType = :eventType)
              AND (:userPattern = '%'
                   OR LOWER(actor.email) LIKE :userPattern ESCAPE '!'
                   OR LOWER(actor.displayName) LIKE :userPattern ESCAPE '!'
                   OR LOWER(target.email) LIKE :userPattern ESCAPE '!'
                   OR LOWER(target.displayName) LIKE :userPattern ESCAPE '!')
            ORDER BY a.createdAt DESC, a.id
            """)
    Page<AuditRow> findAuditEvents(@Param("eventType") String eventType,
                                   @Param("userPattern") String userPattern,
                                   Pageable pageable);

    interface OrganizationRow {
        OrganizationEntity getOrganization();
        long getMembers();
        long getRoles();
    }

    interface RoleRow {
        RoleEntity getRole();
        OrganizationEntity getOrganization();
        long getAssignments();
    }

    interface AuditRow {
        AuditLogEntity getEvent();
        UserEntity getActor();
        UserEntity getTarget();
        OrganizationEntity getOrganization();
    }
}
