import { useCallback, type FormEvent } from 'react';
import { Link, useSearchParams } from 'react-router-dom';
import { AdminShell } from '@/components/layout/AdminShell';
import { Button } from '@/components/ui/Button';
import { Icon } from '@/components/ui/Icon';
import { adminApi } from '@/features/admin/api/adminApi';
import { AdminList } from '@/features/admin/components/AdminList';
import { formatCount, formatDateTime, userLabel } from '@/shared/format';
import { useResource } from '@/shared/hooks/useResource';
import type { AdminAuditEvent } from '@/shared/types/admin';

/** Every event type the backend records (api-endpoints.md §6A.8). */
const EVENT_TYPES = [
  'oauth.refresh_reuse_detected', 'oauth.grant_revoked', 'oauth_client.created', 'oauth_client.deleted', 'oauth_client.disabled', 'oauth_client.enabled',
  'oauth_client.secret_rotated', 'oauth_client.updated',
  'organization.created', 'organization.member_added',
  'role.assigned', 'role.created', 'role.revoked',
  'session.admin_revoked', 'session.refresh_reuse_detected', 'session.revoked',
  'api_key.created', 'api_key.revoked', 'api_key.admin_revoked',
  'mfa.totp_enrolled', 'mfa.totp_removed', 'mfa.admin_removed', 'mfa.recovery_code_used', 'mfa.recovery_codes_replaced',
  'user.created', 'user.email_verified', 'user.password_changed', 'user.password_reset', 'user.platform_admin_granted',
  'user.profile_updated', 'webhook.created', 'webhook.updated', 'webhook.deleted',
];

export function AuditLog() {
  // The filters live in the URL, so Back from a user's page returns to the same results.
  const [params, setParams] = useSearchParams();
  const q = params.get('q') ?? '';
  const event = params.get('event') ?? '';
  const page = Math.max(0, Number.parseInt(params.get('page') ?? '0', 10) || 0);

  const load = useCallback((signal: AbortSignal) => adminApi.auditLog({ q, event, page }, signal), [q, event, page]);
  const events = useResource(load);

  const show = (next: { q?: string; event?: string; page?: number }) => {
    const shown = new URLSearchParams();
    for (const [key, value] of Object.entries({ q, event, page: 0, ...next })) {
      if (value) shown.set(key, String(value));
    }
    setParams(shown);
  };

  const onSearch = (submit: FormEvent<HTMLFormElement>) => {
    submit.preventDefault();
    show({ q: String(new FormData(submit.currentTarget).get('q') ?? '').trim() });
  };

  return (
    <AdminShell active="audit" crumbs={['Admin console', 'Audit Log']} title="Audit Log">
      <div className="audit-tools">
        <form role="search" onSubmit={onSearch} className="flex items-center gap-[10px] flex-1 max-w-[460px]">
          <div className="glass xs p-[8px_12px] flex items-center gap-2 flex-1">
            <Icon name="search" size={14} className="text-fg-3 shrink-0" />
            <input
              key={q}
              type="search"
              name="q"
              defaultValue={q}
              aria-label="Search by user"
              className="bg-transparent border-0 outline-none text-fg-1 w-full text-[13px] font-sans"
              placeholder="Name or email"
            />
          </div>
          <Button type="submit" variant="ghost" size="sm">Search</Button>
        </form>
        <select
          aria-label="Event type"
          value={event}
          onChange={(change) => show({ event: change.target.value })}
          className="glass xs p-[8px_12px] text-fg-1 text-[13px] font-sans [&>option]:text-black"
        >
          <option value="">All events</option>
          {EVENT_TYPES.map(type => <option key={type} value={type}>{type.replaceAll('_', ' ').replace('.', ' · ')}</option>)}
        </select>
        {(q || event) && !!events.data?.items.length && (
          <Button variant="link" size="sm" onClick={() => show({ q:'', event:'' })}>Clear filters</Button>
        )}
        <span role="status" className="ml-auto text-fg-3 text-[12.5px] font-mono">
          {events.data && formatCount(events.data.totalItems, 'event')}
        </span>
      </div>

      <AdminList
        what="audit events"
        resource={events}
        page={page}
        onPage={(next) => show({ page: next })}
        empty={q || event || page > 0 ? {
          title: 'No events found',
          body: 'No event matches these filters.',
          action: <Button variant="ghost" size="sm" onClick={() => show({ q: '', event: '' })}>Clear filters</Button>,
        } : { title: 'No events yet', body: 'Security and access changes appear here as they happen.' }}
      >
        {(items) => (
          <div className="glass overflow-x-auto">
            <table className="tbl audit-table stacked-table">
              <thead>
                <tr>
                  <th>Event</th>
                  <th>Actor</th>
                  <th>Affected user</th>
                  <th>Organization</th>
                  <th>Time</th>
                </tr>
              </thead>
              <tbody>
                {items.map((e) => (
                  <tr key={e.id}>
                    <td>
                      <div className="event-name">{e.eventType.replaceAll('_', ' ').replace('.', ' · ')}</div>
                      <div className="font-mono text-[12px] text-accent-soft">{e.eventType}</div>
                      {Object.entries(e.details).map(([key, value]) => (
                        <div key={key} className="font-mono text-fg-3 text-[11.5px] mt-[2px]">{key}: {value}</div>
                      ))}
                    </td>
                    <td data-label="Actor" className="text-[13px]"><UserCell user={e.actor} none="System" /></td>
                    <td data-label="Affected user" className="text-[13px]"><UserCell user={e.target} none="None" /></td>
                    <td data-label="Organization" className="text-fg-2 text-[13px]">{e.organization?.name ?? 'None'}</td>
                    <td data-label="Time" className="font-mono text-fg-3 text-[12px]">{formatDateTime(e.createdAt)}</td>
                  </tr>
                ))}
              </tbody>
            </table>
          </div>
        )}
      </AdminList>
    </AdminShell>
  );
}

function UserCell({ user, none }: { user: AdminAuditEvent['actor']; none: string }) {
  if (!user) return <span className="text-fg-3">{none}</span>;
  return <Link to={`/admin/users/${user.id}`} className="text-inherit">{userLabel(user)}</Link>;
}
