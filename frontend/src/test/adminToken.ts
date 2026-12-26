/** An unsigned access token, enough for the client-side checks. Real access is enforced by the API. */
export function fakeAccessToken(claims: { scope?: string; sid?: string } = {}): string {
  const encode = (value: object) => btoa(JSON.stringify(value)).replace(/=+$/, '');
  return `${encode({ alg: 'none' })}.${encode({ sub: 'user-1', ...claims })}.`;
}

export function signInAsAdmin(): void {
  localStorage.setItem('authlyn.token', fakeAccessToken({ scope: 'admin', sid: 'session-1' }));
  localStorage.setItem('authlyn.refreshToken', 'refresh-1');
}
