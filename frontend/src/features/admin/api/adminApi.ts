import { authorizedRequest } from '@/features/auth/authorizedRequest';
import type {
  AdminApiKey, AdminAuditEvent, AdminOrganization, AdminPage, AdminRole, AdminSession, AdminSettings, AdminStats, AdminUserDetail,
  AdminUserSummary, OAuthClient, PlatformRole, RegisteredOAuthClient, RegisterOAuthClientRequest, UpdateOAuthClientRequest,
  Webhook, WebhookDelivery, WebhookRequest,
} from '@/shared/types/admin';

export const PAGE_SIZE = 20;

export type UserFilters = { q: string; role: PlatformRole | ''; page: number };
export type AuditFilters = { q: string; event: string; page: number };

const clientPath = (clientId: string) => `/api/admin/oauth/clients/${encodeURIComponent(clientId)}`;

const webhookPath = (id: string) => `/api/admin/webhooks/${encodeURIComponent(id)}`;

/** Admin console endpoints (api-endpoints.md §6A and §7.12). All need a token with the `admin` scope. */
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

  turnOffTwoStepSignIn: (id: string) =>
    authorizedRequest<void>(`/api/admin/users/${encodeURIComponent(id)}/mfa`, { method: 'DELETE' }),

  sessions: (page: number, signal?: AbortSignal) =>
    authorizedRequest<AdminPage<AdminSession>>(`/api/admin/sessions?page=${page}&size=${PAGE_SIZE}`, { signal }),

  revokeSession: (id: string) =>
    authorizedRequest<void>(`/api/admin/sessions/${encodeURIComponent(id)}`, { method: 'DELETE' }),

  apiKeys: (page: number, signal?: AbortSignal) =>
    authorizedRequest<AdminPage<AdminApiKey>>(`/api/admin/api-keys?page=${page}&size=${PAGE_SIZE}`, { signal }),

  revokeApiKey: (id: string) =>
    authorizedRequest<void>(`/api/admin/api-keys/${encodeURIComponent(id)}`, { method: 'DELETE' }),

  organizations: (page: number, signal?: AbortSignal) =>
    authorizedRequest<AdminPage<AdminOrganization>>(`/api/admin/organizations?page=${page}&size=${PAGE_SIZE}`, { signal }),

  roles: (page: number, signal?: AbortSignal) =>
    authorizedRequest<AdminPage<AdminRole>>(`/api/admin/roles?page=${page}&size=${PAGE_SIZE}`, { signal }),

  auditLog: ({ q, event, page }: AuditFilters, signal?: AbortSignal) => {
    const params = new URLSearchParams({ page: String(page), size: String(PAGE_SIZE) });
    if (q) params.set('q', q);
    if (event) params.set('event', event);
    return authorizedRequest<AdminPage<AdminAuditEvent>>(`/api/admin/audit-log?${params}`, { signal });
  },

  webhooks: (signal?: AbortSignal) => authorizedRequest<Webhook[]>('/api/admin/webhooks', { signal }),

  createWebhook: (body: WebhookRequest) =>
    authorizedRequest<Webhook>('/api/admin/webhooks', { method: 'POST', body }),

  updateWebhook: (id: string, body: WebhookRequest) =>
    authorizedRequest<Webhook>(webhookPath(id), { method: 'PUT', body }),

  deleteWebhook: (id: string) => authorizedRequest<void>(webhookPath(id), { method: 'DELETE' }),

  /** Queues a `webhook.test` event. */
  testWebhook: (id: string) => authorizedRequest<void>(`${webhookPath(id)}/test`, { method: 'POST' }),

  webhookDeliveries: (id: string, page: number, signal?: AbortSignal) =>
    authorizedRequest<AdminPage<WebhookDelivery>>(`${webhookPath(id)}/deliveries?page=${page}&size=${PAGE_SIZE}`, { signal }),

  resendWebhookDelivery: (id: string, deliveryId: string) =>
    authorizedRequest<void>(`${webhookPath(id)}/deliveries/${encodeURIComponent(deliveryId)}/resend`, { method: 'POST' }),

  settings: (signal?: AbortSignal) => authorizedRequest<AdminSettings>('/api/admin/settings', { signal }),

  applications: (signal?: AbortSignal) =>
    authorizedRequest<OAuthClient[]>('/api/admin/oauth/clients', { signal }),

  application: (clientId: string, signal?: AbortSignal) =>
    authorizedRequest<OAuthClient>(clientPath(clientId), { signal }),

  registerApplication: (body: RegisterOAuthClientRequest) =>
    authorizedRequest<RegisteredOAuthClient>('/api/admin/oauth/clients', { method: 'POST', body }),

  updateApplication: (clientId: string, body: UpdateOAuthClientRequest) =>
    authorizedRequest<OAuthClient>(clientPath(clientId), { method: 'PATCH', body }),

  rotateApplicationSecret: (clientId: string) =>
    authorizedRequest<{ clientSecret: string }>(`${clientPath(clientId)}/secret`, { method: 'POST' }),

  deleteApplication: (clientId: string) =>
    authorizedRequest<void>(clientPath(clientId), { method: 'DELETE' }),
};
