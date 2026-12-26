import { authorizedRequest } from "@/features/auth/authorizedRequest";
import { clearSession } from "@/features/auth/session";
import type { AccountSession, AuthorizedApplication, CurrentUser, SecurityEvent } from "@/shared/types/auth";

/** Bearer-authenticated identity endpoints (api-endpoints.md §2.4–2.6C, 2.9–2.10, 7.11). */
export const accountApi = {
  me: (signal?: AbortSignal) => authorizedRequest<CurrentUser>("/api/me", { signal }),
  updateProfile: (profile: { displayName: string }) =>
    authorizedRequest<CurrentUser>("/api/me/profile", { method: "PATCH", body: profile }),
  sessions: (signal?: AbortSignal) => authorizedRequest<AccountSession[]>("/api/auth/sessions", { signal }),
  revokeSession: (id: string) =>
    authorizedRequest<void>(`/api/auth/sessions/${encodeURIComponent(id)}`, { method: "DELETE" }),
  logoutOthers: () => authorizedRequest<void>("/api/auth/logout-others", { method: "POST" }),
  changePassword: (passwords: { currentPassword: string; newPassword: string }) =>
    authorizedRequest<void>("/api/auth/password", { method: "POST", body: passwords }),
  securityEvents: (signal?: AbortSignal) =>
    authorizedRequest<SecurityEvent[]>("/api/auth/security-events", { signal }),
  authorizedApplications: (signal?: AbortSignal) =>
    authorizedRequest<AuthorizedApplication[]>("/api/me/oauth/authorizations", { signal }),
  withdrawApplication: (clientId: string) =>
    authorizedRequest<void>(`/api/me/oauth/authorizations/${encodeURIComponent(clientId)}`, { method: "DELETE" }),
  logout: () => authorizedRequest<void>("/api/auth/logout", { method: "POST", body: {} }),
  logoutAll: () => authorizedRequest<void>("/api/auth/logout-all", { method: "POST" }),
  verifyEmail: (token: string) =>
    authorizedRequest<void>("/api/auth/verify-email", { method: "POST", body: { token } }),
  resendVerificationEmail: () => authorizedRequest<void>("/api/auth/verify-email/resend", { method: "POST" }),
};

/**
 * Signs out of this session. The local session is cleared even when the server call
 * fails (offline, token already revoked): the user asked to be signed out here.
 */
export async function signOut(): Promise<void> {
  try {
    await accountApi.logout();
  } catch {
    // best effort
  } finally {
    clearSession();
  }
}
