import { authorizedRequest } from '@/features/auth/authorizedRequest';
import type {
  AdminPage, AdminSession, AdminStats, AdminUserDetail, AdminUserSummary, PlatformRole,
} from '@/shared/types/admin';

export const PAGE_SIZE = 20;

export type UserFilters = { q: string; role: PlatformRole | ''; page: number };

/** Admin console endpoints (api-endpoints.md §6A). All need a token with the `admin` scope. */
export const adminApi = {
  stats: (days: number, signal?: AbortSignal) =>
    authorizedRequest<AdminStats>(`/api/admin/stats?days=${days}`, { signal }),

  users: ({ q, role, page }: UserFilters, signal?: AbortSignal) => {
    const params = new URLSearchParams({ page: String(page), size: String(PAGE_SIZE) });
    if (q) params.set('q', q);
    if (role) params.set('role', role);
    return authorizedRequest<AdminPage<AdminUserSummary>>(`/api/admin/users?${params}`, { signal });
  },

  user: (id: string, signal?: AbortSignal) =>
    authorizedRequest<AdminUserDetail>(`/api/admin/users/${encodeURIComponent(id)}`, { signal }),

  sessions: (page: number, signal?: AbortSignal) =>
    authorizedRequest<AdminPage<AdminSession>>(`/api/admin/sessions?page=${page}&size=${PAGE_SIZE}`, { signal }),

  revokeSession: (id: string) =>
    authorizedRequest<void>(`/api/admin/sessions/${encodeURIComponent(id)}`, { method: 'DELETE' }),
};
