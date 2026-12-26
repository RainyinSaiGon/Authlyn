import { useCallback, useState } from 'react';
import { Link } from 'react-router-dom';
import { AdminShell } from '@/components/layout/AdminShell';
import { Segmented } from '@/components/ui/Segmented';
import { adminApi } from '@/features/admin/api/adminApi';
import { LoadError } from '@/features/admin/components/LoadError';
import { SignInsChart } from '@/features/admin/components/SignInsChart';
import { formatRelative, userLabel } from '@/features/admin/format';
import { useAdminResource } from '@/features/admin/hooks/useAdminResource';
import type { AdminStats } from '@/shared/types/admin';

const PERIODS = [{ value: '7', label: '7d' }, { value: '30', label: '30d' }, { value: '90', label: '90d' }];

const count = (n: number) => n.toLocaleString('en');

const statCards = (stats: AdminStats) => [
  { label: 'USERS', value: stats.users, note: `+${count(stats.newUsersLast7Days)} in 7 days` },
  { label: 'ORGANIZATIONS', value: stats.organizations },
  { label: 'ACTIVE SESSIONS', value: stats.activeSessions },
  { label: 'SIGN-INS · 24H', value: stats.signInsLast24Hours, note: 'sign-ups included' },
];

export function Overview() {
  const [period, setPeriod] = useState('30');
  const load = useCallback((signal: AbortSignal) => adminApi.stats(Number(period), signal), [period]);
  const { data: stats, error, loading, reload } = useAdminResource(load);

  return (
    <AdminShell active="overview" crumbs={['Admin console', 'Overview']} title="Overview">
      {error !== undefined && <LoadError error={error} what="the overview" onRetry={reload} />}
      <div aria-busy={loading}>
        {!stats && loading && <p className="text-fg-3 text-[13px]">Loading…</p>}
        {stats && (
          <>
            <dl className="grid grid-cols-4 gap-[14px] mt-0 mb-[22px]">
              {statCards(stats).map((s) => (
                <div key={s.label} className="glass p-[18px]">
                  <dt className="cap">{s.label}</dt>
                  <dd className="m-0 text-[32px] font-medium mt-[6px] tracking-[-0.02em]">{count(s.value)}</dd>
                  {s.note && <dd className="m-0 text-[12px] mt-1 font-mono text-fg-3">{s.note}</dd>}
                </div>
              ))}
            </dl>

            <div className="grid grid-cols-[1.4fr_1fr] gap-[14px]">
              <div className="glass p-[22px]">
                <div className="flex items-center justify-between mb-[18px]">
                  <h2 className="m-0 text-[16px] font-semibold">Sign-ins per day (UTC)</h2>
                  <Segmented label="Time range" options={PERIODS} value={period} onChange={setPeriod} />
                </div>
                <SignInsChart days={stats.signInsByDay} />
              </div>

              <div className="glass p-[22px]">
                <h2 className="m-0 text-[16px] font-semibold mb-[14px]">Recent sign-ins</h2>
                {stats.recentSignIns.length === 0 && <p className="m-0 text-fg-3 text-[13px]">Nobody has signed in yet.</p>}
                <ul className="m-0 p-0 list-none">
                  {stats.recentSignIns.map((s) => (
                    <li key={s.sessionId} className="flex items-start gap-3 py-[10px] border-b border-border last:border-b-0">
                      <span className="w-[4px] h-[4px] rounded-full bg-accent shrink-0 mt-[8px]" />
                      <div className="text-[13px]">
                        <Link to={`/admin/users/${s.userId}`} className="text-inherit">{userLabel(s)}</Link>
                        <div className="text-fg-3 text-[11.5px] font-mono mt-[2px]">{formatRelative(s.signedInAt)}</div>
                      </div>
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
