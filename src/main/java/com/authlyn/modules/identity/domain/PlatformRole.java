package com.authlyn.modules.identity.domain;

import java.util.Locale;
import java.util.Set;

import jakarta.persistence.AttributeConverter;
import jakarta.persistence.Converter;

import com.fasterxml.jackson.annotation.JsonValue;

/** Platform-wide role. Unrelated to a user's role inside an organization. */
public enum PlatformRole {
    USER(Set.of()),
    ADMIN(Set.of("admin"));

    private final Set<String> accessTokenScopes;

    PlatformRole(Set<String> accessTokenScopes) {
        this.accessTokenScopes = accessTokenScopes;
    }

    /** Scopes this role adds to the user's access tokens. */
    public Set<String> accessTokenScopes() {
        return accessTokenScopes;
    }

    /** The value used in the database and the API. */
    @JsonValue
    public String value() {
        return name().toLowerCase(Locale.ROOT);
    }

    @Converter(autoApply = true)
    public static class PlatformRoleConverter implements AttributeConverter<PlatformRole, String> {

        @Override
        public String convertToDatabaseColumn(PlatformRole role) {
            return role == null ? null : role.value();
        }

        @Override
        public PlatformRole convertToEntityAttribute(String value) {
            return value == null ? null : PlatformRole.valueOf(value.toUpperCase(Locale.ROOT));
        }
    }
}
