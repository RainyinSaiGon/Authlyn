import { postJson } from "@/shared/api/http";
import { oauthBaseUrl } from "@/shared/config/env";
import type { LoginResponse, MfaChallenge, SocialProvider } from "@/shared/types/auth";

/**
 * Full-page URL that starts the provider's OAuth2 login on the backend. With `oauthRequest`, the backend goes on
 * to that application's request afterwards instead of coming back to `/oauth/callback`.
 */
export function socialLoginUrl(provider: SocialProvider, oauthRequest: string | null = null): string {
  const url = `${oauthBaseUrl}/oauth2/authorization/${provider}`;
  return oauthRequest ? `${url}?${new URLSearchParams({ request: oauthRequest })}` : url;
}

/** Trades the one-time `?code=` from the OAuth callback redirect for tokens, or for the question for a second step. */
export function exchangeOAuthCode(code: string): Promise<LoginResponse | MfaChallenge> {
  return postJson<LoginResponse | MfaChallenge, { code: string }>("/api/public/auth/oauth/exchange", { code });
}
