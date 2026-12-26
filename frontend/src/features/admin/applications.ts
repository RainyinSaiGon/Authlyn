import { z } from 'zod';
import type { OAuthClient, OAuthClientType } from '@/shared/types/admin';

/** The kinds of application an admin picks from. Each decides the OAuth client type and grants. */
export const KINDS = {
  browser: {
    label: 'Browser or mobile app',
    hint: 'Runs on the user’s device, so it gets no secret.',
    type: 'public',
    grantTypes: ['authorization_code', 'refresh_token'],
  },
  server: {
    label: 'Website with a server',
    hint: 'Signs users in, and keeps a secret on its server.',
    type: 'confidential',
    grantTypes: ['authorization_code', 'refresh_token'],
  },
  service: {
    label: 'Service without users',
    hint: 'A job or backend that acts for itself, with a secret.',
    type: 'confidential',
    grantTypes: ['client_credentials'],
  },
} as const satisfies Record<string, { label: string; hint: string; type: OAuthClientType; grantTypes: readonly string[] }>;

export type Kind = keyof typeof KINDS;

export const signsUsersIn = (client: Pick<OAuthClient, 'grantTypes'>) => client.grantTypes.includes('authorization_code');

export function kindOf(client: Pick<OAuthClient, 'type' | 'grantTypes'>): Kind {
  if (!signsUsersIn(client)) return 'service';
  return client.type === 'public' ? 'browser' : 'server';
}

type Scope = { value: string; label: string; needsUser?: true; firstPartyOnly?: true };

export const SCOPES: Scope[] = [
  { value: 'openid', label: 'Sign users in', needsUser: true },
  { value: 'profile', label: 'See their name and picture', needsUser: true },
  { value: 'email', label: 'See their email address', needsUser: true },
  { value: 'offline_access', label: 'Stay signed in when they leave', needsUser: true },
  { value: 'orgs:read', label: 'Read organizations, members and roles' },
  { value: 'orgs:write', label: 'Change organizations, members and roles' },
  { value: 'admin', label: 'Manage all of Authlyn, for platform admins', needsUser: true, firstPartyOnly: true },
];

export const scopesFor = (kind: Kind, firstParty: boolean) =>
  SCOPES.filter((s) => (kind !== 'service' || !s.needsUser) && (firstParty || !s.firstPartyOnly));

export const lines = (text: string) => text.split('\n').map((line) => line.trim()).filter(Boolean);

/** Mirrors the backend's rule: https, or http on this computer, and nothing that could point elsewhere. */
function isAllowedUri(value: string): boolean {
  if (!URL.canParse(value) || /[#*,\s\\]/.test(value)) return false;
  const { protocol, hostname, username, password } = new URL(value);
  if (username || password || !/^https?:\/\//.test(value)) return false;
  return protocol === 'https:' || hostname === 'localhost' || hostname === '127.0.0.1';
}

const uris = z.string().superRefine((text, context) => {
  const bad = lines(text).find((line) => !isAllowedUri(line));
  if (bad) context.addIssue({ code: 'custom', message: `Not allowed: ${bad}. Use a full https address.` });
  if (lines(text).length > 20) context.addIssue({ code: 'custom', message: 'Use 20 addresses or fewer' });
});

export const applicationSchema = z
  .object({
    name: z.string().trim().min(1, { error: 'Enter a name' }).max(100, { error: 'Use 100 characters or fewer' }),
    clientId: z.string().regex(/^[a-z0-9][a-z0-9._-]{2,63}$/, {
      error: 'Use 3 to 64 lower-case letters, digits, dots, dashes or underscores',
    }),
    kind: z.enum(['browser', 'server', 'service']),
    redirectUris: uris,
    postLogoutRedirectUris: uris,
    allowedScopes: z.array(z.string()),
    firstParty: z.boolean(),
  })
  .refine(({ kind, redirectUris }) => kind === 'service' || lines(redirectUris).length > 0, {
    path: ['redirectUris'],
    error: 'Enter at least one address',
  });

export type ApplicationValues = z.infer<typeof applicationSchema>;
