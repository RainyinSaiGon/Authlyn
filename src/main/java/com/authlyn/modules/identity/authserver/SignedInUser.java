package com.authlyn.modules.identity.authserver;

import java.util.Optional;
import java.util.UUID;

import org.springframework.security.core.Authentication;
import org.springframework.security.oauth2.core.OAuth2AuthenticationException;
import org.springframework.security.oauth2.core.OAuth2ErrorCodes;
import org.springframework.stereotype.Component;

import com.authlyn.modules.identity.domain.PlatformRole;
import com.authlyn.modules.identity.domain.SessionEntity;
import com.authlyn.modules.identity.domain.UserEntity;
import com.authlyn.modules.identity.repository.SessionJpaRepository;
import com.authlyn.modules.identity.repository.UserJpaRepository;

/** The user and session behind an authorization, as they are now rather than when it was given. */
record SignedInUser(UserEntity user, SessionEntity session) {

    boolean isPlatformAdmin() {
        return user.getPlatformRole() == PlatformRole.ADMIN;
    }

    @Component
    static class Lookup {

        private final UserJpaRepository users;
        private final SessionJpaRepository sessions;

        Lookup(UserJpaRepository users, SessionJpaRepository sessions) {
            this.users = users;
            this.sessions = sessions;
        }

        /** {@code principal} is the one {@link BrowserSessionFilter} made. */
        SignedInUser get(Authentication principal) {
            Optional<SessionEntity> session = sessions.findById(UUID.fromString((String) principal.getDetails()))
                    .filter(SessionEntity::isActive);
            return session.flatMap(s -> users.findById(s.getUserId())
                            .filter(user -> user.getDeletedAt() == null)
                            .map(user -> new SignedInUser(user, s)))
                    .orElseThrow(() -> new OAuth2AuthenticationException(OAuth2ErrorCodes.INVALID_GRANT));
        }
    }
}
