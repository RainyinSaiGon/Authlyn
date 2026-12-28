import type { ReactNode } from 'react';
import { AdminShell } from '@/components/layout/AdminShell';
import { StatusPill } from '@/components/ui/StatusPill';
import { adminApi } from '@/features/admin/api/adminApi';
import { LoadError } from '@/features/admin/components/LoadError';
import { formatCount } from '@/shared/format';
import { useResource } from '@/shared/hooks/useResource';
import type { AdminSettings } from '@/shared/types/admin';

const PROVIDER_NAMES: Record<string, string> = { google: 'Google', github: 'GitHub' };

export function Settings() {
  const { data, error, loading, reload } = useResource(adminApi.settings);

  return (
    <AdminShell active="settings" crumbs={['Admin console', 'Settings']} title="Settings">
      <p className="mt-0 mb-[18px] text-fg-3 text-[13px]">
        How this Authlyn is set up. To change something, set its environment variable and restart.
      </p>
      {error !== undefined && <LoadError error={error} what="the settings" onRetry={reload} />}
      <div aria-busy={loading}>
        {!data && loading && <p className="text-fg-3 text-[13px]">Loading…</p>}
        {data && <Sections settings={data} />}
      </div>
    </AdminShell>
  );
}

function Sections({ settings: s }: { settings: AdminSettings }) {
  return (
    <div className="grid lg:grid-cols-2 gap-[14px]">
      <Section title="Features">
        <Row label="Emails" variable="AUTHLYN_MAIL_ENABLED">
          {s.emailFrom ? <>Sent from {s.emailFrom}</> : <StatusPill tone="warn">No email is sent</StatusPill>}
        </Row>
        <Row label="Two-step sign-in" variable="AUTHLYN_MFA_ENCRYPTION_KEY">
          <Available on={s.twoStepSignIn} />
        </Row>
        <Row label="Social sign-in" variable="SPRING_SECURITY_OAUTH2_CLIENT_REGISTRATION_…">
          {s.signInProviders.map((id) => PROVIDER_NAMES[id] ?? id).join(', ') || 'None'}
        </Row>
        <Row label="Admin assistant" variable="OPENAI_API_KEY">
          <Available on={s.assistant} />
        </Row>
      </Section>
      <Section title="How long things last">
        <Row label="Access token" variable="AUTHLYN_ACCESS_TOKEN_MINUTES">{formatCount(s.accessTokenMinutes, 'minute')}</Row>
        <Row label="Session without use" variable="AUTHLYN_REFRESH_TOKEN_DAYS">{formatCount(s.refreshTokenDays, 'day')}</Row>
        <Row label="Password reset link" variable="AUTHLYN_PASSWORD_RESET_TOKEN_MINUTES">
          {formatCount(s.passwordResetTokenMinutes, 'minute')}
        </Row>
        <Row label="Email verification link" variable="AUTHLYN_EMAIL_VERIFICATION_TOKEN_HOURS">
          {formatCount(s.emailVerificationTokenHours, 'hour')}
        </Row>
      </Section>
      <Section title="Addresses">
        <Row label="Issuer" variable="AUTHLYN_JWT_ISSUER">{s.issuer}</Row>
        <Row label="Website" variable="AUTHLYN_FRONTEND_URL">{s.frontendUrl}</Row>
        <Row label="Websites that may call the API" variable="AUTHLYN_ALLOWED_ORIGINS">{s.allowedOrigins.join(', ') || 'None'}</Row>
      </Section>
      <Section title="Security">
        <Row label="Signing key" variable="AUTHLYN_JWT_PRIVATE_KEY_PATH">
          {s.temporarySigningKey
            ? <StatusPill tone="warn">Temporary: a restart signs everyone out</StatusPill>
            : <StatusPill>Configured</StatusPill>}
        </Row>
        <Row label="Trusted proxies" variable="AUTHLYN_TRUSTED_PROXY_CIDRS">{s.trustedProxies.join(', ') || 'None'}</Row>
      </Section>
    </div>
  );
}

function Section({ title, children }: { title: string; children: ReactNode }) {
  return (
    <section className="glass p-[22px]">
      <h2 className="m-0 mb-[16px] text-[15px] font-semibold">{title}</h2>
      <dl className="m-0 flex flex-col gap-[14px]">{children}</dl>
    </section>
  );
}

function Row({ label, variable, children }: { label: string; variable: string; children: ReactNode }) {
  return (
    <div>
      <dt className="text-fg-3 text-[12.5px]">{label}</dt>
      <dd className="m-0 mt-[3px] text-[14px] break-words">
        {children}
        <code className="block mt-[3px] font-mono text-fg-3 text-[11px] break-all">{variable}</code>
      </dd>
    </div>
  );
}

function Available({ on }: { on: boolean }) {
  return on ? <StatusPill>Available</StatusPill> : <StatusPill tone="warn">Not set up</StatusPill>;
}
