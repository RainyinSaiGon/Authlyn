import { useCallback } from 'react';
import { AccountShell } from '@/components/layout/AccountShell';
import { Button } from '@/components/ui/Button';
import { ChangePasswordForm } from '@/features/account/components/ChangePasswordForm';
import { TwoStepSection } from '@/features/account/components/TwoStepSection';
import { accountApi } from '@/features/auth/api/accountApi';
import { useCurrentUser } from '@/features/auth/hooks/useCurrentUser';
import { describeUserAgent, formatDateTime } from '@/shared/format';
import { useResource } from '@/shared/hooks/useResource';

const EVENT_LABELS: Record<string, string> = {
  'session.started': 'Signed in',
  'session.revoked': 'Signed out another session',
  'session.admin_revoked': 'An administrator signed out a session',
  'session.refresh_reuse_detected': 'Session ended after suspicious activity',
  'oauth.refresh_reuse_detected': 'Connected app signed out after suspicious activity',
  'oauth.grant_revoked': 'Removed a connected app',
  'user.password_changed': 'Password changed',
  'user.password_reset': 'Password reset by email',
  'user.email_verified': 'Email confirmed',
  'user.profile_updated': 'Profile updated',
  'user.platform_admin_granted': 'Made a platform admin',
  'api_key.created': 'API key made',
  'api_key.revoked': 'API key revoked',
  'api_key.admin_revoked': 'API key revoked by an admin',
  'mfa.totp_enrolled': 'Two-step sign-in turned on',
  'mfa.totp_removed': 'Two-step sign-in turned off',
  'mfa.admin_removed': 'Two-step sign-in turned off by an admin',
  'mfa.recovery_code_used': 'Recovery code used',
  'mfa.recovery_codes_replaced': 'New recovery codes made',
};

export function Security() {
  const load = useCallback((signal: AbortSignal) => accountApi.securityEvents(signal), []);
  const { data: events, error, loading, reload } = useResource(load);

  return (
    <AccountShell active="security">
      <p className="eye">SECURITY</p>
      <h1 className="text-[32px] font-medium tracking-[-0.01em] m-0 mt-2 mb-6">
        Your{' '}
        <span className="font-display italic text-mint font-normal">security</span>
      </h1>

      <SignInSections onChanged={reload} />

      <h2 className="text-[18px] font-semibold mt-8 mb-[14px]">Recent security events</h2>
      {error !== undefined && (
        <div role="alert" className="glass p-[22px] flex items-center gap-4 text-[13.5px] mb-[18px]">
          <span>We couldn't load your security events.</span>
          <Button variant="ghost" size="sm" icon="refresh" onClick={reload}>Try again</Button>
        </div>
      )}
      <div aria-busy={loading}>
        {!events && loading && <p className="text-fg-3 text-[13px]">Loading…</p>}
        {events && (
          <div className="glass overflow-x-auto">
            <table className="tbl stacked-table">
              <thead>
                <tr>
                  <th>Event</th>
                  <th>Browser · OS</th>
                  <th>When</th>
                </tr>
              </thead>
              <tbody>
                {events.map((event) => (
                  <tr key={event.id}>
                    <td className="font-medium">{EVENT_LABELS[event.eventType] ?? event.eventType}</td>
                    <td data-label="Browser · OS" className="text-fg-3" title={event.userAgent ?? undefined}>
                      {event.eventType === 'session.started' && describeUserAgent(event.userAgent)}
                    </td>
                    <td data-label="When" className="font-mono text-fg-3 text-[12px]">{formatDateTime(event.createdAt)}</td>
                  </tr>
                ))}
              </tbody>
            </table>
          </div>
        )}
      </div>
    </AccountShell>
  );
}

function SignInSections({ onChanged }: { onChanged: () => void }) {
  const current = useCurrentUser();
  if (current.status === 'loading') return <p className="text-fg-3 text-[13px]">Loading…</p>;
  if (current.status === 'error') {
    return (
      <p role="alert" className="text-danger-soft text-[13px]">
        We couldn't load your account. Refresh the page to try again.
      </p>
    );
  }
  const { hasPassword } = current.user;
  return (
    <>
      <div className="security-settings"><section><h2 className="text-[18px] font-semibold mt-0 mb-[14px]">Password</h2>
      {hasPassword ? <ChangePasswordForm onChanged={onChanged} /> : (
        <p className="glass p-6 m-0 text-fg-2 text-[13.5px]">
          Your account has no password. You sign in with Google or GitHub.
        </p>
      )}
      </section><section><h2 className="text-[18px] font-semibold mt-0 mb-[14px]">Two-step sign-in</h2>
      <TwoStepSection hasPassword={hasPassword} onChanged={onChanged} />
      </section></div>
    </>
  );
}
