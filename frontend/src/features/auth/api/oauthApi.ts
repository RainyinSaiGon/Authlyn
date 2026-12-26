import { request } from '@/shared/api/http';
import type { ConsentDetails, LoginRequest, MfaChallenge, MfaChallengeRequest } from '@/shared/types/auth';

/** What the sign-in and permission pages need when signing in to another application (api-endpoints.md §7.9, §7.10). */
export const oauthApi = {
  /** Signs the browser in with an HttpOnly cookie. Returns no tokens, only the question for a second step. */
  startBrowserSession: (body: LoginRequest) =>
    request<MfaChallenge | undefined>('/api/public/auth/browser-session', { method: 'POST', body }),

  completeMfa: (body: MfaChallengeRequest) =>
    request<void>('/api/public/auth/browser-session/mfa', { method: 'POST', body }),

  consentDetails: (clientId: string, scope: string, signal?: AbortSignal) =>
    request<ConsentDetails>(
      `/api/public/oauth/consent-details?${new URLSearchParams({ client_id: clientId, scope })}`,
      { signal },
    ),
};
