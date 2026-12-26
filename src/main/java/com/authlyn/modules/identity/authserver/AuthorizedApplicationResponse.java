package com.authlyn.modules.identity.authserver;

import java.time.Instant;
import java.util.List;

/** An application a user allowed to use their account. */
public record AuthorizedApplicationResponse(String clientId, String name, String logoUri, String homepageUri,
                                            List<ScopeDescription> scopes, Instant grantedAt) {
}
