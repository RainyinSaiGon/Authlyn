package com.authlyn.modules.identity.domain;

import java.util.Locale;

import com.fasterxml.jackson.annotation.JsonValue;

/** Whether an application can keep a secret. */
public enum OAuthClientType {
    /** Runs on the user's device (a browser or mobile app), so it has no secret. */
    PUBLIC,
    /** Runs on a server and signs in with a secret. */
    CONFIDENTIAL;

    @JsonValue
    public String value() {
        return name().toLowerCase(Locale.ROOT);
    }
}
