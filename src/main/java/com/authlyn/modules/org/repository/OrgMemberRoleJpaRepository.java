package com.authlyn.modules.org.repository;

import java.util.List;
import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;

import com.authlyn.modules.org.domain.OrgMemberRoleEntity;
import com.authlyn.modules.org.domain.OrgMemberRoleId;

public interface OrgMemberRoleJpaRepository extends JpaRepository<OrgMemberRoleEntity, OrgMemberRoleId> {

    List<OrgMemberRoleEntity> findByIdOrgMemberId(UUID orgMemberId);

    /** Returns how many assignments were removed: 1, or 0 if the member did not hold the role. */
    int deleteByIdOrgMemberIdAndIdRoleId(UUID orgMemberId, UUID roleId);
}
