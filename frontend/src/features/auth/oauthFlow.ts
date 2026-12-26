import { useSearchParams } from 'react-router-dom';
import { apiBaseUrl } from '@/shared/config/env';

/** Where the backend decides about an application's sign-in request. A page of the backend, not an API call. */
export const AUTHORIZE_URL = `${apiBaseUrl}/oauth2/authorize`;

/**
 * Set when the user is on their way to another application: the backend sent them here with
 * `?flow=oauth&request=...`, where `request` is the query of the authorize request to go back to.
 */
export function useOAuthRequest(): string | null {
  const [params] = useSearchParams();
  return params.get('flow') === 'oauth' ? params.get('request') : null;
}

/** The same page of the sign-in flow, still on the way to the application. */
export function withOAuthRequest(path: string, oauthRequest: string | null): string {
  return oauthRequest ? `${path}?${new URLSearchParams({ flow: 'oauth', request: oauthRequest })}` : path;
}

/** Goes back to the authorize request, now signed in. Always Authlyn's own endpoint, whatever the request says. */
export function resumeOAuthRequest(oauthRequest: string): void {
  window.location.assign(`${AUTHORIZE_URL}?${oauthRequest}`);
}
