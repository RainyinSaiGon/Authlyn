package com.authlyn.modules.admin.dto;

import java.util.UUID;

import com.authlyn.modules.identity.domain.UserEntity;

public record AdminUserRef(UUID id, String email, String displayName) {

    public static AdminUserRef of(UserEntity user) {
        return user == null ? null : new AdminUserRef(user.getId(), user.getEmail(), user.getDisplayName());
    }
}
