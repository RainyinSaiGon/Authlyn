import { z } from 'zod';

/** What a webhook can be told about (api-endpoints.md §6A.11). */
export const EVENT_GROUPS = [
  { value: 'user.*', label: 'Users', hint: 'sign-up, email, password and profile' },
  { value: 'session.*', label: 'Sessions', hint: 'sessions that were revoked' },
  { value: 'mfa.*', label: 'Two-step sign-in', hint: 'turned on or off, recovery codes' },
  { value: 'api_key.*', label: 'API keys', hint: 'made or revoked' },
  { value: 'organization.*', label: 'Organizations', hint: 'created, members added' },
  { value: 'role.*', label: 'Roles', hint: 'created, given or taken away' },
  { value: 'oauth.*', label: 'Access of applications', hint: 'withdrawn or ended' },
  { value: 'oauth_client.*', label: 'Applications', hint: 'registered or changed' },
];

export const webhookSchema = z.object({
  // Which addresses are allowed depends on the server's settings, so it has the last word.
  url: z.url({ protocol: /^https?$/, error: 'Enter a full address, such as https://example.com/hooks' }),
  events: z.array(z.string()).min(1, { error: 'Choose at least one' }),
});

export type WebhookValues = z.infer<typeof webhookSchema>;

const ERRORS: Record<string, string> = {
  timeout: 'No answer within 10 seconds',
  connection_failed: 'Could not connect',
  unknown_host: 'The host name was not found',
  address_not_allowed: 'The address is in a private network',
};

/** What came of the last attempt, in words. */
export function describeAnswer({ responseStatus, error }: { responseStatus: number | null; error: string | null }): string {
  if (responseStatus !== null) return `Answered ${responseStatus}`;
  return error === null ? 'Not sent yet' : ERRORS[error] ?? 'Could not be sent';
}
