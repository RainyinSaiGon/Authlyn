import type { BrowserContext, Route } from '@playwright/test';

/**
 * In-memory stand-in for the Authlyn identity API (docs/architecture/api-endpoints.md §2),
 * installed on a browser context with `context.route`. It keeps real state, so tests
 * exercise the frontend's real behaviour:
 * - access and refresh tokens are issued per session; refresh tokens are single use and
 *   rotate, and replaying one revokes the session (reuse detection, like the backend);
 * - `/api/me` only accepts a live access token for a live session;
 * - admins' access tokens carry the `admin` scope, and `/api/admin/**` answers 403 without it;
 * - `/oauth2/authorize` signs users in to other applications: it wants the browser session
 *   first, then the user's permission, and ends at the application with a code or an error;
 * - users with two-step sign-in get a challenge instead of a session; the app's code is always `APP_CODE`, and
 *   recovery codes work once;
 * - password reset issues a one-time token and revokes every session on success.
 */

type User = { userId: string; email: string; password: string; displayName: string | null; createdAt: string; admin: boolean; emailVerified: boolean; mfa: 'off' | 'pending' | 'on'; recoveryCodes: string[] };
type Session = { sessionId: string; userId: string; revoked: boolean; createdAt: string; userAgent: string | null };

export const APP_CODE = '123456';
const CREATED_AT = '2024-03-12T00:00:00Z';

export class FakeBackend {
  private users = new Map<string, User>();
  private sessions = new Map<string, Session>();
  private accessTokens = new Map<string, string>(); // token -> sessionId
  private refreshTokens = new Map<string, { sessionId: string; used: boolean }>();
  private resetTokens = new Map<string, { email: string; used: boolean }>();
  private verifyTokens = new Map<string, string>(); // token -> userId
  private auditEvents: object[] = []; // oldest first
  private oauthClients = new Map<string, Record<string, unknown>>();
  private passwordChanges: { userId: string; createdAt: string }[] = [];
  private browserSession: string | null = null; // the session behind the AUTHLYN_AS cookie
  private authorizeRequests = new Map<string, URLSearchParams>(); // consent state -> request
  private allowedApps = new Map<string, { scopes: string[]; grantedAt: string }>(); // `userId clientId`
  private challenges = new Map<string, string>(); // mfaToken -> userId
  private webhooks: { id: string; deliveries: { id: string; status: string }[] }[] = [];
  private apiKeys: { id: string; userId: string }[] = [];
  private counter = 0;

  /** Calls by endpoint, e.g. calls['POST /api/public/auth/refresh']. */
  readonly calls: Record<string, number> = {};
  /** Requests the fake has no handler for. A test should end with this empty. */
  readonly unhandled: string[] = [];

  /** Simulates signing in on another device. */
  signInElsewhere(email: string, userAgent: string): void {
    this.startSession(this.users.get(email)!, userAgent);
  }

  addUser(email: string, password: string, displayName: string | null = null, admin = false): User {
    const user: User = {
      userId: `user-${++this.counter}`, email, password, displayName, createdAt: CREATED_AT, admin, emailVerified: true,
      mfa: 'off', recoveryCodes: [],
    };
    this.users.set(email, user);
    return user;
  }

  /** Simulates every access token expiring (they keep working only after a refresh). */
  expireAccessTokens(): void {
    this.accessTokens.clear();
  }

  /** Simulates "sign out everywhere" from another device. */
  revokeAllSessions(): void {
    for (const session of this.sessions.values()) session.revoked = true;
  }

  /** The reset token the "email" would have contained. */
  lastResetTokenFor(email: string): string | undefined {
    return [...this.resetTokens.entries()].reverse().find(([, v]) => v.email === email)?.[0];
  }

  /** The token in the link that was "emailed" at sign-up. */
  verifyTokenFor(email: string): string | undefined {
    const userId = this.users.get(email)?.userId;
    return [...this.verifyTokens.entries()].find(([, id]) => id === userId)?.[0];
  }

  count(endpoint: string): number {
    return this.calls[endpoint] ?? 0;
  }

  async install(context: BrowserContext): Promise<void> {
    await context.route('**/api/**', (route) => this.handle(route));
    await context.route('**/.well-known/jwks.json', (route) => this.handle(route));
    await context.route(/\/oauth2\/authorize(\?|$)/, (route) => this.handleAuthorize(route));
  }

  private async handleAuthorize(route: Route): Promise<void> {
    const request = route.request();
    if (request.method() === 'GET') {
      const query = new URL(request.url()).search.slice(1);
      if (!this.browserSession) return goTo(route, `/auth/sign-in?${new URLSearchParams({ flow: 'oauth', request: query })}`);
      const asked = new URLSearchParams(query);
      const state = `consent-${++this.counter}`;
      this.authorizeRequests.set(state, asked);
      return goTo(route, `/oauth/consent?${new URLSearchParams({ client_id: asked.get('client_id')!, scope: asked.get('scope')!, state })}`);
    }
    const answer = new URLSearchParams(request.postData() ?? '');
    const asked = this.authorizeRequests.get(answer.get('state') ?? '');
    if (!asked) return goTo(route, '/oauth/error?error=invalid_request');
    this.authorizeRequests.delete(answer.get('state')!);
    if (answer.has('scope')) {
      const { userId } = this.sessions.get(this.browserSession!)!;
      this.allowedApps.set(`${userId} ${asked.get('client_id')}`, { scopes: answer.getAll('scope'), grantedAt: new Date().toISOString() });
    }
    const outcome = answer.has('scope') ? `code=code-for-${answer.getAll('scope').join('+')}` : 'error=access_denied';
    return goTo(route, `${asked.get('redirect_uri')}?${outcome}&state=${asked.get('state')}`);
  }

  private async handle(route: Route): Promise<void> {
    const request = route.request();
    const path = new URL(request.url()).pathname;
    const key = `${request.method()} ${path}`;
    this.calls[key] = (this.calls[key] ?? 0) + 1;
    if (path.startsWith('/api/admin/')) return this.handleAdmin(route, key, path);
    if (key.startsWith('DELETE /api/auth/sessions/')) {
      const caller = this.sessionFor(request.headers()['authorization']);
      if (!caller) return status(route, 401);
      const session = this.sessions.get(path.split('/').pop()!);
      if (session?.userId !== caller.userId) return status(route, 404);
      session.revoked = true;
      return status(route, 204);
    }
    const body = request.postDataJSON() as Record<string, string> | null;

    switch (key) {
      case 'POST /api/public/auth/signup': {
        if (this.users.has(body?.email ?? '')) return status(route, 409);
        const user = this.addUser(body!.email!, body!.password!, body?.displayName ?? null);
        user.emailVerified = false;
        this.verifyTokens.set(`verify-${++this.counter}`, user.userId);
        return json(route, 201, { ...this.startSession(user, request.headers()['user-agent']), createdAt: user.createdAt });
      }
      case 'POST /api/public/auth/login': {
        const user = this.users.get(body?.email ?? '');
        if (!user || user.password !== body?.password) return status(route, 401);
        if (user.mfa === 'on') return this.challenge(route, user);
        return json(route, 200, { ...this.startSession(user, request.headers()['user-agent']), expiresAt: '2030-01-01T00:00:00Z' });
      }
      case 'POST /api/public/auth/browser-session': {
        const user = this.users.get(body?.email ?? '');
        if (!user || user.password !== body?.password) return status(route, 401);
        if (user.mfa === 'on') return this.challenge(route, user);
        this.browserSession = this.startSession(user, request.headers()['user-agent']).sessionId;
        return status(route, 204);
      }
      case 'POST /api/public/auth/mfa/challenge':
      case 'POST /api/public/auth/browser-session/mfa': {
        const userId = this.challenges.get(body?.mfaToken ?? '');
        if (!userId) return status(route, 401);
        const user = this.userById(userId);
        if (!this.useCode(user, body!.code!)) return status(route, 403);
        this.challenges.delete(body!.mfaToken!);
        const session = this.startSession(user, request.headers()['user-agent']);
        if (path.endsWith('/challenge')) return json(route, 200, { ...session, expiresAt: '2030-01-01T00:00:00Z' });
        this.browserSession = session.sessionId;
        return status(route, 204);
      }
      case 'GET /api/auth/mfa':
      case 'POST /api/auth/mfa/totp/enroll':
      case 'POST /api/auth/mfa/totp/confirm':
      case 'POST /api/auth/mfa/totp/disable':
      case 'POST /api/auth/mfa/recovery-codes': {
        const session = this.sessionFor(request.headers()['authorization']);
        if (!session) return status(route, 401);
        return this.handleMfa(route, this.userById(session.userId), key, body);
      }
      case 'GET /api/public/oauth/consent-details': {
        const query = new URL(request.url()).searchParams;
        const session = this.browserSession ? this.sessions.get(this.browserSession) : undefined;
        return json(route, 200, {
          client: { clientId: query.get('client_id'), name: 'Acme', logoUri: null, homepageUri: null },
          signedInAs: session ? this.userById(session.userId).email : null,
          requestedScopes: query.get('scope')!.split(' ').map((scope) => ({ scope, description: `Use ${scope}` })),
          previouslyGrantedScopes: [],
        });
      }
      case 'POST /api/public/auth/refresh': {
        const entry = this.refreshTokens.get(body?.refreshToken ?? '');
        const session = entry && this.sessions.get(entry.sessionId);
        if (!entry || !session || session.revoked) return status(route, 401);
        if (entry.used) {
          session.revoked = true; // reuse detection
          return status(route, 401);
        }
        entry.used = true;
        const { accessToken, refreshToken } = this.issueTokens(session.sessionId);
        return json(route, 200, { accessToken, refreshToken, accessTokenExpiresAt: '2030-01-01T00:00:00Z' });
      }
      case 'GET /api/me': {
        const session = this.sessionFor(request.headers()['authorization']);
        if (!session) return status(route, 401);
        const user = this.userById(session.userId);
        return json(route, 200, profileJson(user));
      }
      case 'PATCH /api/me/profile': {
        const session = this.sessionFor(request.headers()['authorization']);
        if (!session) return status(route, 401);
        const user = this.userById(session.userId);
        user.displayName = body?.displayName || null;
        return json(route, 200, profileJson(user));
      }
      case 'GET /api/auth/sessions': {
        const current = this.sessionFor(request.headers()['authorization']);
        if (!current) return status(route, 401);
        const others = this.activeSessionsOf(current.userId).filter((s) => s !== current);
        return json(route, 200, [current, ...others].map((s) => ({
          id: s.sessionId, userAgent: s.userAgent, createdAt: s.createdAt, lastSeenAt: s.createdAt,
          expiresAt: '2030-01-01T00:00:00Z', current: s === current,
        })));
      }
      case 'POST /api/auth/password': {
        const current = this.sessionFor(request.headers()['authorization']);
        if (!current) return status(route, 401);
        const user = this.userById(current.userId);
        if (user.password !== body?.currentPassword) return status(route, 403);
        user.password = body!.newPassword!;
        for (const s of this.activeSessionsOf(user.userId)) if (s !== current) s.revoked = true;
        this.passwordChanges.push({ userId: user.userId, createdAt: new Date().toISOString() });
        return status(route, 204);
      }
      case 'GET /api/auth/security-events': {
        const current = this.sessionFor(request.headers()['authorization']);
        if (!current) return status(route, 401);
        const mine = <T extends { userId: string }>(items: Iterable<T>) => [...items].filter((i) => i.userId === current.userId);
        return json(route, 200, [
          ...mine(this.passwordChanges).map((c, i) => (
            { id: `change-${i}`, eventType: 'user.password_changed', userAgent: null, createdAt: c.createdAt })),
          ...mine(this.sessions.values()).map((s) => (
            { id: s.sessionId, eventType: 'session.started', userAgent: s.userAgent, createdAt: s.createdAt })),
        ].sort((a, b) => b.createdAt.localeCompare(a.createdAt)));
      }
      case 'POST /api/auth/logout-others': {
        const current = this.sessionFor(request.headers()['authorization']);
        if (!current) return status(route, 401);
        for (const s of this.activeSessionsOf(current.userId)) if (s !== current) s.revoked = true;
        return status(route, 204);
      }
      case 'POST /api/auth/verify-email': {
        const session = this.sessionFor(request.headers()['authorization']);
        if (!session) return status(route, 401);
        const user = this.userById(session.userId);
        if (!user.emailVerified && this.verifyTokens.get(body?.token ?? '') !== user.userId) return status(route, 400);
        user.emailVerified = true;
        return status(route, 204);
      }
      case 'POST /api/auth/logout': {
        const session = this.sessionFor(request.headers()['authorization']);
        if (!session) return status(route, 401);
        session.revoked = true;
        return status(route, 204);
      }
      case 'POST /api/public/auth/password-reset/request': {
        if (this.users.has(body?.email ?? '')) {
          this.resetTokens.set(`reset-${++this.counter}`, { email: body!.email!, used: false });
        }
        return status(route, 204); // same answer whether or not the account exists
      }
      case 'POST /api/public/auth/password-reset/confirm': {
        const entry = this.resetTokens.get(body?.resetToken ?? '');
        if (!entry || entry.used) return status(route, 401);
        entry.used = true;
        const user = this.users.get(entry.email)!;
        user.password = body!.newPassword!;
        for (const s of this.sessions.values()) if (s.userId === user.userId) s.revoked = true;
        return status(route, 204);
      }
      case 'GET /api/me/api-keys':
      case 'POST /api/me/api-keys': {
        const session = this.sessionFor(request.headers()['authorization']);
        if (!session) return status(route, 401);
        if (request.method() === 'GET') return json(route, 200, this.apiKeys.filter((k) => k.userId === session.userId));
        const id = `key-${++this.counter}`;
        const { name, scopes } = body as unknown as { name: string; scopes: string[] };
        const apiKey = { id, userId: session.userId, name, prefix: `ak_${id}`, scopes, createdAt: CREATED_AT, lastUsedAt: null, expiresAt: null };
        this.apiKeys.unshift(apiKey);
        return json(route, 201, { apiKey, key: `ak_${id}-secret` });
      }
      case 'GET /api/me/oauth/authorizations': {
        const session = this.sessionFor(request.headers()['authorization']);
        if (!session) return status(route, 401);
        const mine = [...this.allowedApps].filter(([key]) => key.startsWith(`${session.userId} `));
        return json(route, 200, mine.map(([key, { scopes, grantedAt }]) => ({
          clientId: key.split(' ')[1], name: 'Acme', logoUri: null, homepageUri: null, grantedAt,
          scopes: scopes.map((scope) => ({ scope, description: `Use ${scope}` })),
        })));
      }
      case 'DELETE /api/me/oauth/authorizations/acme-web': {
        const session = this.sessionFor(request.headers()['authorization']);
        if (!session) return status(route, 401);
        return status(route, this.allowedApps.delete(`${session.userId} acme-web`) ? 204 : 404);
      }
      case 'GET /.well-known/jwks.json':
        return json(route, 200, { keys: [{ kty: 'RSA', kid: 'authlyn-key-1', use: 'sig', alg: 'RS256', n: 'x'.repeat(342), e: 'AQAB' }] });
      default:
        if (key.startsWith('DELETE /api/me/api-keys/')) {
          const id = path.split('/').pop();
          this.apiKeys = this.apiKeys.filter((k) => k.id !== id);
          return status(route, 204);
        }
        this.unhandled.push(key);
        return status(route, 404);
    }
  }

  private challenge(route: Route, user: User): Promise<void> {
    const mfaToken = `mfa-${++this.counter}`;
    this.challenges.set(mfaToken, user.userId);
    return json(route, 202, { mfaToken, expiresAt: '2030-01-01T00:00:00Z' });
  }

  private useCode(user: User, code: string): boolean {
    if (code === APP_CODE) return true;
    const left = user.recoveryCodes.filter((c) => c !== code);
    const used = left.length < user.recoveryCodes.length;
    user.recoveryCodes = left;
    return used;
  }

  private handleMfa(route: Route, user: User, key: string, body: Record<string, string> | null): Promise<void> {
    const newCodes = () => {
      user.recoveryCodes = Array.from({ length: 8 }, () => `code-${++this.counter}`);
      return json(route, 200, { recoveryCodes: user.recoveryCodes });
    };
    switch (key) {
      case 'GET /api/auth/mfa':
        return json(route, 200, {
          available: true, enabled: user.mfa === 'on', enabledAt: user.mfa === 'on' ? CREATED_AT : null,
          recoveryCodesLeft: user.recoveryCodes.length,
        });
      case 'POST /api/auth/mfa/totp/enroll':
        if (user.password !== body?.password) return status(route, 403);
        user.mfa = 'pending';
        return json(route, 200, { secret: 'JBSWY3DPEHPK3PXP', otpauthUri: 'otpauth://totp/Authlyn:maya?secret=JBSWY3DPEHPK3PXP' });
      case 'POST /api/auth/mfa/totp/confirm':
        if (user.mfa !== 'pending') return status(route, 409);
        if (body?.code !== APP_CODE) return status(route, 403);
        user.mfa = 'on';
        return newCodes();
      default:
        if (user.mfa !== 'on') return status(route, 409);
        if (!this.useCode(user, body!.code!)) return status(route, 403);
        if (key.endsWith('/recovery-codes')) return newCodes();
        user.mfa = 'off';
        user.recoveryCodes = [];
        return status(route, 204);
    }
  }

  /** The admin console (§6A). Filters and paging are left to the backend's own tests. */
  private handleAdmin(route: Route, key: string, path: string): Promise<void> {
    const caller = this.sessionFor(route.request().headers()['authorization']);
    if (!caller) return status(route, 401);
    if (!this.userById(caller.userId).admin) return status(route, 403);

    const sessionJson = (s: Session) => {
      const user = this.userById(s.userId);
      return {
        id: s.sessionId, userId: user.userId, email: user.email, displayName: user.displayName, userAgent: s.userAgent,
        createdAt: s.createdAt, lastSeenAt: s.createdAt, expiresAt: '2030-01-01T00:00:00Z',
      };
    };
    const active = [...this.sessions.values()].filter((s) => !s.revoked).reverse();
    const userJson = (user: User) => ({
      id: user.userId, email: user.email, emailVerified: user.emailVerified, displayName: user.displayName,
      platformRole: user.admin ? 'admin' : 'user', createdAt: user.createdAt,
      lastActiveAt: active.find((s) => s.userId === user.userId)?.createdAt ?? null, organizations: [],
    });
    const page = (items: unknown[]) => ({ items, page: 0, size: 20, totalItems: items.length, totalPages: 1 });

    if (key === 'GET /api/admin/stats') {
      return json(route, 200, {
        users: this.users.size, newUsersLast7Days: 0, organizations: 0, activeSessions: active.length,
        signInsLast24Hours: this.sessions.size,
        signInsByDay: [{ date: new Date().toISOString().slice(0, 10), count: this.sessions.size }],
        recentSignIns: active.slice(0, 5).map(sessionJson).map(({ id, userId, email, displayName, createdAt }) => (
          { sessionId: id, userId, email, displayName, signedInAt: createdAt }
        )),
      });
    }
    if (key === 'GET /api/admin/users') return json(route, 200, page([...this.users.values()].map(userJson)));
    if (key === 'GET /api/admin/api-keys') {
      return json(route, 200, page(this.apiKeys.map((k) => {
        const { email, displayName } = this.userById(k.userId);
        return { ...k, email, displayName };
      })));
    }
    if (path.startsWith('/api/admin/webhooks')) return this.handleWebhooks(route, path.split('/').slice(4));
    if (key === 'GET /api/admin/settings') {
      return json(route, 200, {
        issuer: 'https://auth.pagoda.dev', frontendUrl: 'https://pagoda.dev', allowedOrigins: ['https://pagoda.dev'],
        trustedProxies: ['10.0.0.0/8'], signInProviders: ['github', 'google'], twoStepSignIn: true,
        emailFrom: 'Authlyn <no-reply@pagoda.dev>', temporarySigningKey: false, assistant: true,
        accessTokenMinutes: 15, refreshTokenDays: 30, passwordResetTokenMinutes: 60, emailVerificationTokenHours: 24,
      });
    }
    if (key === 'GET /api/admin/sessions') return json(route, 200, page(active.map(sessionJson)));

    if (key === 'GET /api/admin/organizations') {
      return json(route, 200, page([{ id: 'org-1', name: 'Pagoda', slug: 'pagoda', createdAt: CREATED_AT, members: 2, roles: 1 }]));
    }
    if (key === 'GET /api/admin/roles') {
      return json(route, 200, page([{
        id: 'role-1', key: 'billing', name: 'Billing', description: null, systemRole: false,
        organization: { id: 'org-1', name: 'Pagoda' }, assignments: 1, createdAt: CREATED_AT,
      }]));
    }
    if (key === 'GET /api/admin/audit-log') return json(route, 200, page([...this.auditEvents].reverse()));

    if (path.startsWith('/api/admin/oauth/clients')) return this.handleClients(route, path.split('/')[5], path.endsWith('/secret'));

    const [, , , collection, id] = path.split('/');
    if (collection === 'users' && path.endsWith('/mfa') && route.request().method() === 'DELETE') {
      const user = this.userById(id!);
      user.mfa = 'off';
      user.recoveryCodes = [];
      return status(route, 204);
    }
    if (collection === 'users' && route.request().method() === 'GET') {
      const user = [...this.users.values()].find((u) => u.userId === id);
      if (!user) return status(route, 404);
      return json(route, 200, {
        ...userJson(user), signInMethods: ['password'], twoStepSignIn: user.mfa === 'on',
        sessions: active.filter((s) => s.userId === id).map(sessionJson),
      });
    }
    if (collection === 'api-keys' && route.request().method() === 'DELETE') {
      this.apiKeys = this.apiKeys.filter((k) => k.id !== id);
      return status(route, 204);
    }
    if (collection === 'sessions' && route.request().method() === 'DELETE') {
      const session = this.sessions.get(id ?? '');
      if (!session) return status(route, 404);
      session.revoked = true;
      const ref = ({ userId, email, displayName }: User) => ({ id: userId, email, displayName });
      this.auditEvents.push({
        id: `event-${++this.counter}`, eventType: 'session.admin_revoked', actor: ref(this.userById(caller.userId)),
        target: ref(this.userById(session.userId)), organization: null, details: { sessionId: session.sessionId },
        createdAt: new Date().toISOString(),
      });
      return status(route, 204);
    }
    this.unhandled.push(key);
    return status(route, 404);
  }

  /** The client registry (§7.12). Its validation is left to the backend's own tests. */
  private handleClients(route: Route, clientId: string | undefined, secret: boolean): Promise<void> {
    const method = route.request().method();
    const body = route.request().postDataJSON() as Record<string, unknown> | null;
    if (!clientId) {
      if (method === 'GET') return json(route, 200, [...this.oauthClients.values()]);
      const id = String(body!.clientId);
      if (this.oauthClients.has(id)) return status(route, 409);
      const client = { ...body, enabled: true, logoUri: null, homepageUri: null, createdAt: new Date().toISOString() };
      this.oauthClients.set(id, client);
      return json(route, 201, { client, clientSecret: body!.type === 'confidential' ? `secret-${++this.counter}` : null });
    }
    const client = this.oauthClients.get(clientId);
    if (!client) return status(route, 404);
    if (secret) return json(route, 200, { clientSecret: `secret-${++this.counter}` });
    if (method === 'DELETE') {
      this.oauthClients.delete(clientId);
      return status(route, 204);
    }
    if (method === 'PATCH') Object.assign(client, body);
    return json(route, 200, client);
  }

  /** Deliveries arrive at once: tests sent here never fail. */
  private handleWebhooks(route: Route, [id, action]: (string | undefined)[]): Promise<void> {
    const method = route.request().method();
    const body = route.request().postDataJSON() as object | null;
    const shown = ({ deliveries, ...webhook }: (typeof this.webhooks)[number]) => (
      { ...webhook, lastStatus: deliveries[0]?.status ?? null }
    );
    if (!id) {
      if (method === 'GET') return json(route, 200, this.webhooks.map(shown));
      const webhook = { ...body, id: `webhook-${++this.counter}`, createdAt: CREATED_AT, deliveries: [] };
      this.webhooks.push(webhook);
      return json(route, 201, shown(webhook));
    }
    const webhook = this.webhooks.find((w) => w.id === id);
    if (!webhook) return status(route, 404);
    if (action === 'test') {
      webhook.deliveries.unshift(Object.assign({ id: `delivery-${++this.counter}`, status: 'delivered' }, {
        eventType: 'webhook.test', payload: {}, attempts: 1, responseStatus: 202, error: null,
        createdAt: CREATED_AT, nextAttemptAt: null, deliveredAt: CREATED_AT,
      }));
      return status(route, 202);
    }
    if (action === 'deliveries' && method === 'GET') {
      const items = webhook.deliveries;
      return json(route, 200, { items, page: 0, size: 20, totalItems: items.length, totalPages: 1 });
    }
    if (method === 'PUT') return json(route, 200, shown(Object.assign(webhook, body)));
    this.webhooks = this.webhooks.filter((w) => w !== webhook);
    return status(route, 204);
  }

  private activeSessionsOf(userId: string): Session[] {
    return [...this.sessions.values()].filter((s) => s.userId === userId && !s.revoked);
  }

  private userById(userId: string): User {
    return [...this.users.values()].find((u) => u.userId === userId)!;
  }

  private startSession(user: User, userAgent: string | null = null) {
    const sessionId = `session-${++this.counter}`;
    this.sessions.set(sessionId, { sessionId, userId: user.userId, revoked: false, createdAt: new Date().toISOString(), userAgent });
    return { userId: user.userId, sessionId, ...this.issueTokens(sessionId) };
  }

  private issueTokens(sessionId: string) {
    const admin = this.userById(this.sessions.get(sessionId)!.userId).admin;
    const accessToken = fakeJwt({ jti: `access-${++this.counter}`, sid: sessionId, ...(admin && { scope: 'admin' }) });
    const refreshToken = `refresh-${++this.counter}`;
    this.accessTokens.set(accessToken, sessionId);
    this.refreshTokens.set(refreshToken, { sessionId, used: false });
    return { accessToken, refreshToken };
  }

  private sessionFor(authorization: string | undefined): Session | undefined {
    const token = authorization?.replace(/^Bearer /, '') ?? '';
    const session = this.sessions.get(this.accessTokens.get(token) ?? '');
    return session && !session.revoked ? session : undefined;
  }
}

function profileJson({ userId, email, emailVerified, displayName, createdAt }: User) {
  return { userId, email, emailVerified, displayName, createdAt, hasPassword: true, identities: [] };
}

/** An unsigned token with the claims the frontend reads. */
function fakeJwt(claims: object): string {
  const encode = (value: object) => Buffer.from(JSON.stringify(value)).toString('base64url');
  return `${encode({ alg: 'none' })}.${encode(claims)}.`;
}

function json(route: Route, statusCode: number, body: unknown) {
  return route.fulfill({ status: statusCode, contentType: 'application/json', body: JSON.stringify(body) });
}

/** Stands in for a redirect: the browser would follow a real one without asking the fake again. */
function goTo(route: Route, url: string) {
  return route.fulfill({ contentType: 'text/html', body: `<script>location.replace(${JSON.stringify(url)})</script>` });
}

function status(route: Route, statusCode: number) {
  return route.fulfill({ status: statusCode, body: '' });
}
