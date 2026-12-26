package com.authlyn.modules.identity.authserver;

import java.util.List;

/** {@code signedInAs} is the email of the account the answer will be for, or null when nobody is signed in. */
public record ConsentDetailsResponse(Client client, String signedInAs, List<ScopeDescription> requestedScopes,
                                     List<String> previouslyGrantedScopes) {

    public record Client(String clientId, String name, String logoUri, String homepageUri) {
    }
}
