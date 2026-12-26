/** `POST /api/public/auth/login` and `POST /api/public/auth/oauth/exchange` (api-endpoints.md §2.2, §3.3). */
export type LoginResponse = {
  userId: string;
  sessionId: string;
  accessToken: string;
  refreshToken: string;
  expiresAt: string;
};

/** The `202` answer to a sign-in when the user turned on two-step sign-in (§2.2A). */
export type MfaChallenge = {
  mfaToken: string;
  expiresAt: string;
};

export type MfaChallengeRequest = {
  mfaToken: string;
  /** From the authenticator app, or a recovery code. */
  code: string;
};

/** `GET /api/auth/mfa` (§2.11). */
export type MfaStatus = {
  /** False when the server has no key to encrypt secrets with. */
  available: boolean;
  enabled: boolean;
  enabledAt: string | null;
  recoveryCodesLeft: number;
};

/** `POST /api/auth/mfa/totp/enroll` (§2.11). */
export type TotpEnrollment = {
  secret: string;
  /** The text of the QR code. */
  otpauthUri: string;
};

/** `GET /api/me/api-keys` (§2.12). */
export type ApiKey = {
  id: string;
  name: string;
  /** The first characters, to recognise the key by. */
  prefix: string;
  scopes: string[];
  createdAt: string;
  lastUsedAt: string | null;
  expiresAt: string | null;
};

export type CreateApiKeyRequest = {
  name: string;
  scopes: string[];
  /** Null for a key that never expires. */
  expiresInDays: number | null;
};

/** `POST /api/public/auth/signup` (§2.1). */
export type SignupResponse = {
  userId: string;
  sessionId: string;
  accessToken: string;
  refreshToken: string;
  createdAt: string;
};

/** `POST /api/public/auth/refresh` (§2.3). */
export type RefreshResponse = {
  accessToken: string;
  refreshToken: string;
  accessTokenExpiresAt: string;
};

/** `GET /api/me` (§2.4). */
export type CurrentUser = {
  userId: string;
  email: string;
  emailVerified: boolean;
  displayName: string | null;
  createdAt: string;
  hasPassword: boolean;
  /** Social accounts that sign in to this user. */
  identities: { provider: string; email: string | null }[];
};

/** `GET /api/auth/security-events` (§2.6C). */
export type SecurityEvent = {
  id: string;
  eventType: string;
  /** Only sign-ins (`session.started`) have one. */
  userAgent: string | null;
  createdAt: string;
};

/** One of the user's own sessions, `GET /api/auth/sessions` (§2.6A). */
export type AccountSession = {
  id: string;
  userAgent: string | null;
  createdAt: string;
  lastSeenAt: string;
  expiresAt: string;
  current: boolean;
};

export type SignupRequest = {
  email: string;
  password: string;
  displayName?: string;
};

export type LoginRequest = {
  email: string;
  password: string;
};

export type PasswordResetConfirmRequest = {
  resetToken: string;
  newPassword: string;
};

/** What the client keeps after any successful sign-in. */
export type StoredSession = {
  userId: string;
  sessionId: string;
  accessToken: string;
  refreshToken: string;
};

export type SocialProvider = "google" | "github";

/** A permission in words a user understands. */
export interface ScopeDescription {
  scope: string;
  description: string;
}

/** Backend `AuthorizedApplicationResponse`: an application the user allowed to use their account. */
export interface AuthorizedApplication {
  clientId: string;
  name: string;
  logoUri: string | null;
  homepageUri: string | null;
  scopes: ScopeDescription[];
  grantedAt: string;
}

/** Backend `ConsentDetailsResponse`: what an application asks for, and what the user allowed it earlier. */
export interface ConsentDetails {
  client: { clientId: string; name: string; logoUri: string | null; homepageUri: string | null };
  /** The account the answer is for; null when nobody is signed in any more. */
  signedInAs: string | null;
  requestedScopes: ScopeDescription[];
  previouslyGrantedScopes: string[];
}
