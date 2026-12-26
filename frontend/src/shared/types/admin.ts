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

/** `GET /api/admin/users/{userId}` (§6A.3). */
export type AdminUserDetail = AdminUserSummary & {
  signInMethods: string[];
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
