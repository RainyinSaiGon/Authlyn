package com.authlyn.modules.apikey;

/** The only answer that ever holds the key itself. */
public record CreatedApiKeyResponse(ApiKeyResponse apiKey, String key) {}
