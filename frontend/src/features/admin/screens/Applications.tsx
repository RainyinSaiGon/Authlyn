import { Link } from 'react-router-dom';
import { AdminShell } from '@/components/layout/AdminShell';
import { EmptyState } from '@/components/ui/EmptyState';
import { StatusPill } from '@/components/ui/StatusPill';
import { adminApi } from '@/features/admin/api/adminApi';
import { KINDS, kindOf } from '@/features/admin/applications';
import { LoadError } from '@/features/admin/components/LoadError';
import { formatDateTime } from '@/shared/format';
import { useResource } from '@/shared/hooks/useResource';

const newApplication = <Link to="/admin/new-app" className="btn btn-primary btn-sm">New application</Link>;

export function Applications() {
  const { data: applications, error, loading, reload } = useResource(adminApi.applications);

  return (
    <AdminShell active="apps" crumbs={['Admin console', 'Applications']} title="Applications" actions={newApplication}>
      <p className="mt-0 mb-[18px] text-fg-3 text-[13px]">
        The applications that may use Authlyn for sign-in.
      </p>
      {error !== undefined && <LoadError error={error} what="the applications" onRetry={reload} />}
      <div aria-busy={loading}>
        {!applications && loading && <p className="text-fg-3 text-[13px]">Loading…</p>}
        {applications?.length === 0 && (
          <EmptyState title="No applications yet" body="Register the first one to get its client ID." />
        )}
        {applications && applications.length > 0 && (
          <div className="glass overflow-x-auto">
            <table className="tbl stacked-table">
              <thead>
                <tr>
                  <th>Application</th>
                  <th>Client ID</th>
                  <th>Redirects to</th>
                  <th>Registered</th>
                  <th>Status</th>
                </tr>
              </thead>
              <tbody>
                {applications.map((a) => (
                  <tr key={a.clientId}>
                    <td>
                      <Link to={`/admin/apps/${a.clientId}`} className="font-medium text-inherit">{a.name}</Link>
                      <div className="text-fg-3 text-[12px] mt-[2px]">{KINDS[kindOf(a)].label}</div>
                    </td>
                    <td data-label="Client ID" className="font-mono text-[12px] text-accent-soft">{a.clientId}</td>
                    <td data-label="Redirects to" className="font-mono text-fg-3 text-[12px] break-all">
                      {a.redirectUris.length > 0 ? <div>{a.redirectUris.map((uri) => <div key={uri}>{uri}</div>)}</div> : 'None'}
                    </td>
                    <td data-label="Registered" className="font-mono text-fg-3 text-[12px]">{formatDateTime(a.createdAt)}</td>
                    <td data-label="Status">
                      <StatusPill tone={a.enabled ? 'ok' : 'warn'}>{a.enabled ? 'Enabled' : 'Disabled'}</StatusPill>
                    </td>
                  </tr>
                ))}
              </tbody>
            </table>
          </div>
        )}
      </div>
    </AdminShell>
  );
}
