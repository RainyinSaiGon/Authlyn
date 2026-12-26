package com.authlyn.modules.org.repository;

import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import com.authlyn.modules.org.domain.OrgMemberEntity;

public interface OrgMemberJpaRepository extends JpaRepository<OrgMemberEntity, UUID> {

    Optional<OrgMemberEntity> findByOrgIdAndUserId(UUID orgId, UUID userId);

    List<OrgMemberEntity> findByOrgId(UUID orgId);

    List<OrgMemberEntity> findByUserId(UUID userId);

    @Query("""
            SELECT m.userId AS userId, o.id AS orgId, o.name AS name, o.slug AS slug, m.status AS status
            FROM OrgMemberEntity m JOIN OrganizationEntity o ON o.id = m.orgId
            WHERE m.userId IN :userIds AND o.deletedAt IS NULL
            ORDER BY o.name
            """)
    List<Membership> findMembershipsByUserIds(@Param("userIds") Collection<UUID> userIds);

    interface Membership {
        UUID getUserId();
        UUID getOrgId();
        String getName();
        String getSlug();
        String getStatus();
    }
}
