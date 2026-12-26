package com.authlyn.modules.identity.authserver;

import java.util.Collection;
import java.util.List;

/** A scope in words a user understands. */
public record ScopeDescription(String scope, String description) {

    /** In the order pages list them. */
    private static final List<ScopeDescription> KNOWN = List.of(
            new ScopeDescription("openid", "Know which Authlyn account is yours"),
            new ScopeDescription("profile", "See your name"),
            new ScopeDescription("email", "See your email address"),
            new ScopeDescription("orgs:read", "See your organizations, members and roles"),
            new ScopeDescription("orgs:write", "Create organizations, and manage members and roles where you are an admin"),
            new ScopeDescription("admin", "Manage the whole Authlyn platform as you"),
            new ScopeDescription("offline_access", "Keep this access while you are not using the app"));

    static List<ScopeDescription> of(Collection<String> scopes) {
        return KNOWN.stream().filter(known -> scopes.contains(known.scope())).toList();
    }
}
