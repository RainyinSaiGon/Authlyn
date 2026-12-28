import { Icon } from '@/components/ui/Icon';
import { Avatar } from '@/components/ui/Avatar';
import { useCallback, useState } from 'react';
import { Link } from 'react-router-dom';
import { AdminShell } from '@/components/layout/AdminShell';
import { Segmented } from '@/components/ui/Segmented';
import { adminApi } from '@/features/admin/api/adminApi';
import { LoadError } from '@/features/admin/components/LoadError';
import { SignInsChart } from '@/features/admin/components/SignInsChart';
import { formatRelative, userLabel } from '@/shared/format';
import { useResource } from '@/shared/hooks/useResource';
import type { AdminStats } from '@/shared/types/admin';

const PERIODS = [{ value: '7', label: '7d' }, { value: '30', label: '30d' }, { value: '90', label: '90d' }];

const count = (n: number) => n.toLocaleString('en');

const statCards = (stats: AdminStats) => [
  { label: 'Users', icon: 'users', value: stats.users, note: `+${count(stats.newUsersLast7Days)} in 7 days` },
  { label: 'Organizations', icon: 'building', value: stats.organizations },
  { label: 'Active sessions', icon: 'device', value: stats.activeSessions },
  { label: 'Sign-ins · 24h', icon: 'activity', value: stats.signInsLast24Hours, note: 'sign-ups included' },
 ] as const;

export function Overview() {
  const [period, setPeriod] = useState('30');
  const load = useCallback((signal: AbortSignal) => adminApi.stats(Number(period), signal), [period]);
  const { data: stats, error, loading, reload } = useResource(load);

  return (
    <AdminShell active="overview" crumbs={['Admin console', 'Overview']} title="Overview" actions={
      <Link className="btn btn-ghost" to="/admin/audit"><Icon name="logs" /> View audit log</Link>
    }>
      {error !== undefined && <LoadError error={error} what="the overview" onRetry={reload} />}
      <div aria-busy={loading}>
        {!stats && loading && <p className="text-fg-3 text-[13px]">Loading…</p>}
        {stats && (
          <>
            <dl className="metrics">
              {statCards(stats).map((s) => (
                <div key={s.label} className="glass p-[18px]">
                  <dt className="metric-title">{s.label}<Icon name={s.icon} size={17} /></dt>
                  <dd className="m-0 text-[32px] font-medium mt-[6px] tracking-[-0.02em]">{count(s.value)}</dd>
                  {'note' in s && <dd className="metric-note">{s.note}</dd>}
                </div>
              ))}
            </dl>

            <div className="overview-panels">
              <div className="glass p-[22px]">
                <div className="flex flex-wrap gap-3 items-center justify-between mb-[18px]">
                  <h2 className="m-0 text-[16px] font-semibold">Sign-ins per day (UTC)</h2>
                  <Segmented label="Time range" options={PERIODS} value={period} onChange={setPeriod} />
                </div>
                <SignInsChart key={period} days={stats.signInsByDay} />
              </div>

              <div className="glass p-[22px]">
                <h2 className="m-0 text-[16px] font-semibold mb-[14px]">Recent sign-ins</h2>
                {stats.recentSignIns.length === 0 && <p className="m-0 text-fg-3 text-[13px]">Nobody has signed in yet.</p>}
                <ul className="m-0 p-0 list-none">
                  {stats.recentSignIns.map((s) => (
                    <li key={s.sessionId} className="recent-login">
                      <span aria-hidden="true"><Avatar name={userLabel(s)} /></span>
                      <Link to={`/admin/users/${s.userId}`}>{userLabel(s)}</Link>
                      <time dateTime={s.signedInAt}>{formatRelative(s.signedInAt)}</time>
                    </li>
                  ))}
                </ul>
              </div>
            </div>
          </>
        )}
      </div>
    </AdminShell>
  );
}
