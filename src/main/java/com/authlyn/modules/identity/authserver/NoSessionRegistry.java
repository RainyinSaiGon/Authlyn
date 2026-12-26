package com.authlyn.modules.identity.authserver;

import java.util.List;

import org.springframework.security.core.session.SessionInformation;
import org.springframework.security.core.session.SessionRegistry;
import org.springframework.stereotype.Component;

/**
 * Spring would keep every signed-in browser's HTTP session in memory, to put its id in ID tokens. Authlyn puts
 * its own session there instead ({@link ApplicationTokenGenerator}), so there is nothing to keep.
 */
@Component
class NoSessionRegistry implements SessionRegistry {

    @Override
    public List<Object> getAllPrincipals() {
        return List.of();
    }

    @Override
    public List<SessionInformation> getAllSessions(Object principal, boolean includeExpiredSessions) {
        return List.of();
    }

    @Override
    public SessionInformation getSessionInformation(String sessionId) {
        return null;
    }

    @Override
    public void refreshLastRequest(String sessionId) {
        // Nothing is kept.
    }

    @Override
    public void registerNewSession(String sessionId, Object principal) {
        // Nothing is kept.
    }

    @Override
    public void removeSessionInformation(String sessionId) {
        // Nothing is kept.
    }
}
