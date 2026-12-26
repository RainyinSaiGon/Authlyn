import type { ApiKey } from './auth';

/** Admin console contracts (api-endpoints.md §6A). */

export type PlatformRole = 'user' | 'admin';

export type AdminPage<T> = {
  items: T[];
  page: number;
  size: number;
  totalItems: number;
  totalPages: number;
};

/** `GET /api/admin/stats` (§6A.1). */
export type AdminStats = {
  users: number;
  newUsersLast7Days: number;
  organizations: number;
  activeSessions: number;
  signInsLast24Hours: number;
  /** One entry per UTC day (`YYYY-MM-DD`), oldest first. */
  signInsByDay: { date: string; count: number }[];
  recentSignIns: {
    sessionId: string;
    userId: string;
    email: string;
    displayName: string | null;
    signedInAt: string;
  }[];
};

/** `GET /api/admin/users` (§6A.2). */
export type AdminUserSummary = {
  id: string;
  email: string;
  emailVerified: boolean;
  displayName: string | null;
  platformRole: PlatformRole;
  createdAt: string;
  lastActiveAt: string | null;
  organizations: { id: string; name: string; slug: string; membership: string }[];
};

/** `GET /api/admin/sessions` (§6A.4). */
export type AdminSession = {
  id: string;
  userId: string;
  email: string;
  displayName: string | null;
  userAgent: string | null;
  createdAt: string;
  lastSeenAt: string;
  expiresAt: string;
};

/** `GET /api/admin/api-keys` (§6A.9). The user is the key's owner. */
export type AdminApiKey = ApiKey & { userId: string; email: string; displayName: string | null };

/** `GET /api/admin/settings` (§6A.10). */
export type AdminSettings = {
  issuer: string;
  frontendUrl: string;
  allowedOrigins: string[];
  trustedProxies: string[];
  signInProviders: string[];
  twoStepSignIn: boolean;
  /** Null when no email is sent. */
  emailFrom: string | null;
  temporarySigningKey: boolean;
  assistant: boolean;
  accessTokenMinutes: number;
  refreshTokenDays: number;
  passwordResetTokenMinutes: number;
  emailVerificationTokenHours: number;
};

/** `GET /api/admin/webhooks` (§6A.11). */
export type Webhook = WebhookRequest & {
  id: string;
  createdAt: string;
  /** Of its newest delivery; null when there is none. */
  lastStatus: WebhookDelivery['status'] | null;
};

export type WebhookRequest = {
  url: string;
  /** Groups of event types, such as `user.*`. */
  events: string[];
  enabled: boolean;
};

export type WebhookDelivery = {
  id: string;
  eventType: string;
  payload: Record<string, unknown>;
  status: 'pending' | 'delivered' | 'failed';
  attempts: number;
  /** What the receiver answered at the last attempt, or `error` when there was no answer. */
  responseStatus: number | null;
  error: string | null;
  createdAt: string;
  nextAttemptAt: string | null;
  deliveredAt: string | null;
};

/** `GET /api/admin/users/{userId}` (§6A.3). */
export type AdminUserDetail = AdminUserSummary & {
  signInMethods: string[];
  twoStepSignIn: boolean;
  sessions: AdminSession[];
};

/** `GET /api/admin/organizations` (§6A.6). */
export type AdminOrganization = {
  id: string;
  name: string;
  slug: string;
  createdAt: string;
  members: number;
  roles: number;
};

/** `GET /api/admin/roles` (§6A.7). */
export type AdminRole = {
  id: string;
  key: string;
  name: string;
  description: string | null;
  systemRole: boolean;
  organization: { id: string; name: string };
  assignments: number;
  createdAt: string;
};

type AuditUser = { id: string; email: string; displayName: string | null };

/** `GET /api/admin/audit-log` (§6A.8). */
export type AdminAuditEvent = {
  id: string;
  eventType: string;
  /** `null` when the system acted on its own. */
  actor: AuditUser | null;
  target: AuditUser | null;
  organization: { id: string; name: string } | null;
  details: Record<string, string>;
  createdAt: string;
};

/** The public signing keys at `GET /.well-known/jwks.json`. */
export type JwkSet = {
  keys: { kid: string; kty: string; alg: string; use: string; n: string; e: string }[];
};

export type OAuthClientType = 'public' | 'confidential';

/** An application that can use Authlyn for sign-in: `GET /api/admin/oauth/clients` (§7.12). */
export type OAuthClient = {
  clientId: string;
  name: string;
  type: OAuthClientType;
  redirectUris: string[];
  postLogoutRedirectUris: string[];
  grantTypes: string[];
  allowedScopes: string[];
  audiences: string[];
  /** Made by the owners of this Authlyn, so users aren't asked for consent. */
  firstParty: boolean;
  enabled: boolean;
  logoUri: string | null;
  homepageUri: string | null;
  createdAt: string;
};

export type RegisterOAuthClientRequest = Pick<
  OAuthClient,
  'clientId' | 'name' | 'type' | 'redirectUris' | 'postLogoutRedirectUris' | 'grantTypes' | 'allowedScopes' | 'audiences' | 'firstParty'
>;

export type UpdateOAuthClientRequest = Partial<
  Pick<OAuthClient, 'name' | 'redirectUris' | 'postLogoutRedirectUris' | 'allowedScopes' | 'enabled'>
>;

/** `clientSecret` is only ever sent here, and is `null` for a public client. */
export type RegisteredOAuthClient = { client: OAuthClient; clientSecret: string | null };
