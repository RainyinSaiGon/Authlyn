type AccessTokenClaims = { scope?: unknown; sid?: unknown };

/** Reads the token's payload without verifying it: only for deciding what to show. The API enforces access. */
function readClaims(token: string): AccessTokenClaims {
  try {
    return JSON.parse(atob(token.split('.')[1]!.replace(/-/g, '+').replace(/_/g, '/'))) as AccessTokenClaims;
  } catch {
    return {};
  }
}

export function hasScope(token: string, scope: string): boolean {
  const claim = readClaims(token).scope;
  return typeof claim === 'string' && claim.split(' ').includes(scope);
}

/** The session the token belongs to, from its `sid` claim. */
export function sessionIdOf(token: string): string | undefined {
  const { sid } = readClaims(token);
  return typeof sid === 'string' ? sid : undefined;
}
