package com.authlyn.modules.identity.dto;

/** What a first sign-in step leads to: tokens, or the question for a second step. */
public sealed interface SignInResponse permits LoginResponse, MfaChallengeResponse {}
