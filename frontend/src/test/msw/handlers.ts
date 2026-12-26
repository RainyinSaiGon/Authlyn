import { http, HttpResponse } from 'msw';
import type {
  AdminApiKey, AdminAuditEvent, AdminOrganization, AdminPage, AdminRole, AdminSession, AdminSettings, AdminStats, AdminUserDetail, AdminUserSummary, JwkSet, Webhook, WebhookDelivery,
  OAuthClient, RegisterOAuthClientRequest, UpdateOAuthClientRequest,
} from '@/shared/types/admin';
import type { AccountSession, AuthorizedApplication, ConsentDetails, ApiKey, CurrentUser, MfaStatus, SecurityEvent, LoginResponse, RefreshResponse, SignupResponse, TotpEnrollment } from '@/shared/types/auth';

/** Fake backend for tests: happy paths for every identity and admin console endpoint. Override per test with `server.use`. */

export const testUser: CurrentUser = {
  userId: 'user-1',
  email: 'maya.tran@pagoda.dev',
  emailVerified: true,
  displayName: 'Maya Tran',
  createdAt: '2024-03-12T00:00:00Z',
  hasPassword: true,
  identities: [{ provider: 'github', email: 'maya@github.example' }],
};

export const loginResponse: LoginResponse = {
  userId: testUser.userId,
  sessionId: 'session-1',
  accessToken: 'access-1',
  refreshToken: 'refresh-1',
  expiresAt: '2026-11-14T00:15:00Z',
};

export const consentDetails: ConsentDetails = {
  client: { clientId: 'acme-web', name: 'Acme', logoUri: null, homepageUri: 'https://acme.example' },
  signedInAs: testUser.email,
  requestedScopes: [
    { scope: 'openid', description: 'Know which Authlyn account is yours' },
    { scope: 'email', description: 'See your email address' },
  ],
  previouslyGrantedScopes: ['openid'],
};

export const authorizedApplications: AuthorizedApplication[] = [
  {
    clientId: 'acme-web', name: 'Acme', logoUri: null, homepageUri: 'https://acme.example',
    scopes: consentDetails.requestedScopes, grantedAt: '2026-12-26T04:00:00Z',
  },
  {
    clientId: 'notes', name: 'Notes', logoUri: null, homepageUri: null,
    scopes: [consentDetails.requestedScopes[0]], grantedAt: '2026-12-20T04:00:00Z',
  },
];

export const apiKeys: ApiKey[] = [
  {
    id: 'key-1', name: 'Backup script', prefix: 'ak_1a2b3c4d', scopes: ['orgs:read'],
    createdAt: '2026-12-26T04:00:00Z', lastUsedAt: null, expiresAt: null,
  },
  {
    id: 'key-2', name: 'Old script', prefix: 'ak_5e6f7a8b', scopes: ['orgs:read', 'orgs:write'],
    createdAt: '2026-01-01T04:00:00Z', lastUsedAt: '2026-01-20T04:00:00Z', expiresAt: '2026-01-31T04:00:00Z',
  },
];

export const adminSettings: AdminSettings = {
  issuer: 'https://auth.pagoda.dev', frontendUrl: 'https://pagoda.dev', allowedOrigins: ['https://pagoda.dev'],
  trustedProxies: ['10.0.0.0/8'], signInProviders: ['github', 'google'], twoStepSignIn: true,
  emailFrom: 'Authlyn <no-reply@pagoda.dev>', temporarySigningKey: false, assistant: true,
  accessTokenMinutes: 15, refreshTokenDays: 30, passwordResetTokenMinutes: 60, emailVerificationTokenHours: 24,
};

export const webhooks: Webhook[] = [
  {
    id: 'webhook-1', url: 'https://crm.pagoda.dev/hooks', events: ['session.*', 'user.*'], enabled: true,
    createdAt: '2026-12-26T04:00:00Z', lastStatus: 'failed',
  },
  {
    id: 'webhook-2', url: 'https://audit.pagoda.dev/in', events: ['role.*'], enabled: false,
    createdAt: '2026-12-26T04:00:00Z', lastStatus: null,
  },
];

const delivery = {
  payload: { userId: 'user-1', actorId: 'user-1', organizationId: null, details: { method: 'password' } },
  createdAt: '2026-12-26T04:00:00Z', nextAttemptAt: null, deliveredAt: null, error: null, responseStatus: null,
};

export const webhookDeliveries: WebhookDelivery[] = [
  { ...delivery, id: 'delivery-1', eventType: 'user.created', status: 'failed', attempts: 6, error: 'timeout' },
  { ...delivery, id: 'delivery-2', eventType: 'user.password_changed', status: 'pending', attempts: 1, responseStatus: 503, nextAttemptAt: '2027-01-26T04:00:00Z' },
  { ...delivery, id: 'delivery-3', eventType: 'session.revoked', status: 'delivered', attempts: 1, responseStatus: 202, deliveredAt: '2026-12-26T04:00:03Z' },
];

export const mfaOff: MfaStatus = { available: true, enabled: false, enabledAt: null, recoveryCodesLeft: 0 };
export const mfaOn: MfaStatus = { available: true, enabled: true, enabledAt: '2026-12-26T04:00:00Z', recoveryCodesLeft: 8 };
export const totpEnrollment: TotpEnrollment = {
  secret: 'JBSWY3DPEHPK3PXP',
  otpauthUri: 'otpauth://totp/Authlyn:maya.tran%40pagoda.dev?secret=JBSWY3DPEHPK3PXP&issuer=Authlyn',
};
export const recoveryCodes = ['aaaa-bbbb-cccc-dddd', 'eeee-ffff-gggg-hhhh'];

export const signupResponse: SignupResponse = {
  userId: testUser.userId,
  sessionId: 'session-1',
  accessToken: 'access-1',
  refreshToken: 'refresh-1',
  createdAt: '2026-11-14T00:00:00Z',
};

export const refreshResponse: RefreshResponse = {
  accessToken: 'access-2',
  refreshToken: 'refresh-2',
  accessTokenExpiresAt: '2026-11-14T00:30:00Z',
};

export const adminSessions: AdminSession[] = [
  {
    id: 'session-1', userId: 'user-1', email: 'maya.tran@pagoda.dev', displayName: 'Maya Tran',
    userAgent: 'Mozilla/5.0 (Macintosh; Intel Mac OS X 10_15_7) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/140.0.0.0 Safari/537.36',
    createdAt: '2026-12-25T04:00:00Z', lastSeenAt: '2026-12-26T04:00:00Z', expiresAt: '2027-01-24T04:00:00Z',
  },
  {
    id: 'session-2', userId: 'user-2', email: 'jon@pagoda.dev', displayName: null, userAgent: null,
    createdAt: '2026-12-24T04:00:00Z', lastSeenAt: '2026-12-24T04:00:00Z', expiresAt: '2027-01-23T04:00:00Z',
  },
];

export const adminApiKeys: AdminApiKey[] = apiKeys.map((key, i) => {
  const { userId, email, displayName } = adminSessions[i]!;
  return { ...key, userId, email, displayName };
});

export const accountSessions: AccountSession[] = adminSessions.map(({ id, userAgent, createdAt, lastSeenAt, expiresAt }, i) => (
  { id, userAgent, createdAt, lastSeenAt, expiresAt, current: i === 0 }
));

export const securityEvents: SecurityEvent[] = [
  { id: 'event-9', eventType: 'user.password_changed', userAgent: null, createdAt: '2026-12-26T04:00:00Z' },
  { id: 'session-1', eventType: 'session.started', userAgent: adminSessions[0]!.userAgent, createdAt: '2026-12-25T04:00:00Z' },
];

export const adminUsers: AdminUserSummary[] = [
  {
    id: 'user-1', email: 'maya.tran@pagoda.dev', emailVerified: true, displayName: 'Maya Tran', platformRole: 'admin',
    createdAt: '2024-03-12T00:00:00Z', lastActiveAt: '2026-12-26T04:00:00Z',
    organizations: [{ id: 'org-1', name: 'Pagoda', slug: 'pagoda', membership: 'admin' }],
  },
  {
    id: 'user-2', email: 'jon@pagoda.dev', emailVerified: false, displayName: null, platformRole: 'user',
    createdAt: '2026-12-01T00:00:00Z', lastActiveAt: null, organizations: [],
  },
];

export const adminUserDetail: AdminUserDetail = {
  ...adminUsers[1]!, signInMethods: ['password', 'google'], twoStepSignIn: false, sessions: [adminSessions[1]!],
};

export const adminStats: AdminStats = {
  users: 1247, newUsersLast7Days: 42, organizations: 84, activeSessions: 214, signInsLast24Hours: 9,
  signInsByDay: [{ date: '2026-12-25', count: 3 }, { date: '2026-12-26', count: 9 }],
  recentSignIns: [
    { sessionId: 'session-1', userId: 'user-1', email: 'maya.tran@pagoda.dev', displayName: 'Maya Tran', signedInAt: '2026-12-26T04:00:00Z' },
  ],
};

export const adminOrganizations: AdminOrganization[] = [
  { id: 'org-1', name: 'Pagoda', slug: 'pagoda-prod', createdAt: '2026-12-01T00:00:00Z', members: 1204, roles: 1 },
];

export const adminRoles: AdminRole[] = [
  {
    id: 'role-1', key: 'billing-admin', name: 'Billing Administrator', description: 'Manages invoices', systemRole: false,
    organization: { id: 'org-1', name: 'Pagoda' }, assignments: 3, createdAt: '2026-12-02T00:00:00Z',
  },
];

export const adminAuditEvents: AdminAuditEvent[] = [
  {
    id: 'event-2', eventType: 'role.assigned', actor: { id: 'user-1', email: 'maya.tran@pagoda.dev', displayName: 'Maya Tran' },
    target: { id: 'user-2', email: 'jon@pagoda.dev', displayName: null }, organization: { id: 'org-1', name: 'Pagoda' },
    details: { role: 'billing-admin' }, createdAt: '2026-12-26T04:00:00Z',
  },
  {
    id: 'event-1', eventType: 'user.platform_admin_granted', actor: null,
    target: { id: 'user-1', email: 'maya.tran@pagoda.dev', displayName: 'Maya Tran' }, organization: null,
    details: {}, createdAt: '2026-12-25T04:00:00Z',
  },
];

export const oauthClients: OAuthClient[] = [
  {
    clientId: 'acme-web', name: 'Acme', type: 'public', redirectUris: ['https://acme.example/callback'],
    postLogoutRedirectUris: [], grantTypes: ['authorization_code', 'refresh_token'], allowedScopes: ['email', 'openid'],
    audiences: ['authlyn-api'], firstParty: false, enabled: true, logoUri: null, homepageUri: null,
    createdAt: '2026-12-26T04:00:00Z',
  },
  {
    clientId: 'billing-job', name: 'Billing job', type: 'confidential', redirectUris: [], postLogoutRedirectUris: [],
    grantTypes: ['client_credentials'], allowedScopes: ['orgs:read'], audiences: ['authlyn-api'], firstParty: true,
    enabled: false, logoUri: null, homepageUri: null, createdAt: '2026-12-25T04:00:00Z',
  },
];

const oauthClient = (clientId: unknown) => oauthClients.find((c) => c.clientId === clientId);

export const jwkSet: JwkSet = {
  keys: [{ kty: 'RSA', kid: 'authlyn-key-1', use: 'sig', alg: 'RS256', n: 'x'.repeat(342), e: 'AQAB' }],
};

export const adminPage = <T>(items: T[], over: Partial<AdminPage<T>> = {}): AdminPage<T> => ({
  items, page: 0, size: 20, totalItems: items.length, totalPages: items.length ? 1 : 0, ...over,
});

export const handlers = [
  http.post('*/api/public/auth/login', () => HttpResponse.json(loginResponse)),
  http.post('*/api/public/auth/mfa/challenge', () => HttpResponse.json(loginResponse)),
  http.post('*/api/public/auth/browser-session/mfa', () => new HttpResponse(null, { status: 204 })),
  http.post('*/api/public/auth/signup', () => HttpResponse.json(signupResponse, { status: 201 })),
  http.post('*/api/public/auth/refresh', () => HttpResponse.json(refreshResponse)),
  http.post('*/api/public/auth/password-reset/request', () => new HttpResponse(null, { status: 204 })),
  http.post('*/api/public/auth/password-reset/confirm', () => new HttpResponse(null, { status: 204 })),
  http.post('*/api/public/auth/browser-session', () => new HttpResponse(null, { status: 204 })),
  http.get('*/api/public/oauth/consent-details', () => HttpResponse.json(consentDetails)),
  http.post('*/api/public/auth/oauth/exchange', () => HttpResponse.json(loginResponse)),
  http.get('*/api/me', () => HttpResponse.json(testUser)),
  http.patch('*/api/me/profile', async ({ request }) => {
    const { displayName } = await request.json() as { displayName: string };
    return HttpResponse.json({ ...testUser, displayName: displayName || null });
  }),
  http.get('*/api/me/oauth/authorizations', () => HttpResponse.json(authorizedApplications)),
  http.delete('*/api/me/oauth/authorizations/:clientId', () => new HttpResponse(null, { status: 204 })),
  http.get('*/api/auth/sessions', () => HttpResponse.json(accountSessions)),
  http.delete('*/api/auth/sessions/:id', () => new HttpResponse(null, { status: 204 })),
  http.post('*/api/auth/password', () => new HttpResponse(null, { status: 204 })),
  http.get('*/api/me/api-keys', () => HttpResponse.json(apiKeys)),
  http.post('*/api/me/api-keys', () => HttpResponse.json({ apiKey: apiKeys[0], key: 'ak_secret' }, { status: 201 })),
  http.delete('*/api/me/api-keys/:id', () => new HttpResponse(null, { status: 204 })),
  http.get('*/api/auth/mfa', () => HttpResponse.json(mfaOff)),
  http.post('*/api/auth/mfa/totp/enroll', () => HttpResponse.json(totpEnrollment)),
  http.post('*/api/auth/mfa/totp/confirm', () => HttpResponse.json({ recoveryCodes })),
  http.post('*/api/auth/mfa/totp/disable', () => new HttpResponse(null, { status: 204 })),
  http.post('*/api/auth/mfa/recovery-codes', () => HttpResponse.json({ recoveryCodes })),
  http.get('*/api/auth/security-events', () => HttpResponse.json(securityEvents)),
  http.post('*/api/auth/logout-others', () => new HttpResponse(null, { status: 204 })),
  http.post('*/api/auth/verify-email', () => new HttpResponse(null, { status: 204 })),
  http.post('*/api/auth/verify-email/resend', () => new HttpResponse(null, { status: 204 })),
  http.post('*/api/auth/logout', () => new HttpResponse(null, { status: 204 })),
  http.post('*/api/auth/logout-all', () => new HttpResponse(null, { status: 204 })),
  http.get('*/api/admin/stats', () => HttpResponse.json(adminStats)),
  http.get('*/api/admin/users', () => HttpResponse.json(adminPage(adminUsers))),
  http.get('*/api/admin/users/:id', () => HttpResponse.json(adminUserDetail)),
  http.delete('*/api/admin/users/:id/mfa', () => new HttpResponse(null, { status: 204 })),
  http.get('*/api/admin/api-keys', () => HttpResponse.json(adminPage(adminApiKeys))),
  http.delete('*/api/admin/api-keys/:id', () => new HttpResponse(null, { status: 204 })),
  http.get('*/api/admin/webhooks', () => HttpResponse.json(webhooks)),
  http.get('*/api/admin/webhooks/:id/deliveries', ({ params }) => (
    HttpResponse.json(adminPage(params.id === 'webhook-1' ? webhookDeliveries : []))
  )),
  http.get('*/api/admin/settings', () => HttpResponse.json(adminSettings)),
  http.get('*/api/admin/sessions', () => HttpResponse.json(adminPage(adminSessions))),
  http.get('*/api/admin/organizations', () => HttpResponse.json(adminPage(adminOrganizations))),
  http.get('*/api/admin/roles', () => HttpResponse.json(adminPage(adminRoles))),
  http.get('*/api/admin/audit-log', () => HttpResponse.json(adminPage(adminAuditEvents))),
  http.get('*/api/admin/oauth/clients', () => HttpResponse.json(oauthClients)),
  http.post('*/api/admin/oauth/clients', async ({ request }) => {
    const body = await request.json() as RegisterOAuthClientRequest;
    const client: OAuthClient = { ...body, enabled: true, logoUri: null, homepageUri: null, createdAt: '2026-12-26T05:00:00Z' };
    return HttpResponse.json({ client, clientSecret: body.type === 'confidential' ? 'secret-1' : null }, { status: 201 });
  }),
  http.get('*/api/admin/oauth/clients/:id', ({ params }) => {
    const client = oauthClient(params.id);
    return client ? HttpResponse.json(client) : new HttpResponse(null, { status: 404 });
  }),
  http.patch('*/api/admin/oauth/clients/:id', async ({ params, request }) =>
    HttpResponse.json({ ...oauthClient(params.id), ...await request.json() as UpdateOAuthClientRequest })),
  http.post('*/api/admin/oauth/clients/:id/secret', () => HttpResponse.json({ clientSecret: 'secret-2' })),
  http.delete('*/api/admin/oauth/clients/:id', () => new HttpResponse(null, { status: 204 })),
  http.get('*/.well-known/jwks.json', () => HttpResponse.json(jwkSet)),
  http.delete('*/api/admin/sessions/:id', () => new HttpResponse(null, { status: 204 })),
];
