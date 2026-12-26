import { apiUrl, request } from '@/shared/api/http';
import type { JwkSet } from '@/shared/types/admin';

const JWKS_PATH = '/.well-known/jwks.json';

/** The address other services use to verify Authlyn's tokens. */
export const jwksUrl = () => apiUrl(JWKS_PATH);

/** Public: the signing keys need no token. */
export const fetchJwks = (signal?: AbortSignal) => request<JwkSet>(JWKS_PATH, { signal });
