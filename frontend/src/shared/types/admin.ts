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
