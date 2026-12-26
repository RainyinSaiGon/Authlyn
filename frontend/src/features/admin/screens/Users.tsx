import { useCallback, type FormEvent } from 'react';
import { Link, useSearchParams } from 'react-router-dom';
import { AdminShell } from '@/components/layout/AdminShell';
import { Avatar } from '@/components/ui/Avatar';
import { Button } from '@/components/ui/Button';
import { EmptyState } from '@/components/ui/EmptyState';
import { Icon } from '@/components/ui/Icon';
import { Segmented } from '@/components/ui/Segmented';
import { StatusPill } from '@/components/ui/StatusPill';
import { adminApi } from '@/features/admin/api/adminApi';
import { LoadError } from '@/features/admin/components/LoadError';
import { Pagination } from '@/features/admin/components/Pagination';
import { formatDateTime, formatRelative, userLabel } from '@/features/admin/format';
import { useAdminResource } from '@/features/admin/hooks/useAdminResource';

const ROLES = [{ value: '', label: 'All' }, { value: 'admin', label: 'Admins' }, { value: 'user', label: 'Users' }];

export function Users() {
  // The search lives in the URL, so Back from a user's page returns to the same results.
  const [params, setParams] = useSearchParams();
  const q = params.get('q') ?? '';
  const roleParam = params.get('role');
  const role = roleParam === 'admin' || roleParam === 'user' ? roleParam : '';
  const page = Math.max(0, Number.parseInt(params.get('page') ?? '0', 10) || 0);

  const load = useCallback((signal: AbortSignal) => adminApi.users({ q, role, page }, signal), [q, role, page]);
  const { data, error, loading, reload } = useAdminResource(load);

  const show = (next: { q?: string; role?: string; page?: number }) => {
    const shown = new URLSearchParams();
    for (const [key, value] of Object.entries({ q, role, page: 0, ...next })) {
      if (value) shown.set(key, String(value));
    }
    setParams(shown);
  };

  const onSearch = (event: FormEvent<HTMLFormElement>) => {
    event.preventDefault();
    show({ q: String(new FormData(event.currentTarget).get('q') ?? '').trim() });
  };

  return (
    <AdminShell active="users" crumbs={['Admin console', 'Users']} title="Users">
      <div className="flex items-center gap-[10px] mb-[18px]">
        <form role="search" onSubmit={onSearch} className="flex items-center gap-[10px] flex-1 max-w-[460px]">
          <div className="glass xs p-[8px_12px] flex items-center gap-2 flex-1">
            <Icon name="search" size={14} className="text-fg-3 shrink-0" />
            <input
              key={q}
              type="search"
              name="q"
              defaultValue={q}
              aria-label="Search users"
              className="bg-transparent border-0 outline-none text-fg-1 w-full text-[13px] font-sans"
              placeholder="Search by name, email, or user ID"
            />
          </div>
          <Button type="submit" variant="ghost" size="sm">Search</Button>
        </form>
        <Segmented label="Platform role" options={ROLES} value={role} onChange={(value) => show({ role: value })} />
        <span role="status" className="ml-auto text-fg-3 text-[12.5px] font-mono">
          {data && `${data.totalItems.toLocaleString('en')} ${data.totalItems === 1 ? 'user' : 'users'}`}
        </span>
      </div>

      {error !== undefined && <LoadError error={error} what="the users" onRetry={reload} />}
      <div aria-busy={loading}>
        {!data && loading && <p className="text-fg-3 text-[13px]">Loading…</p>}
        {data?.items.length === 0 && (
          <EmptyState
            title="No users found"
            body="No account matches this search."
            action={(q || role || page > 0) && (
              <Button variant="ghost" size="sm" onClick={() => show({ q: '', role: '' })}>Clear filters</Button>
            )}
          />
        )}
        {data && data.items.length > 0 && (
          <div className="glass overflow-x-auto">
            <table className="tbl">
              <thead>
                <tr>
                  <th>User</th>
                  <th>Platform role</th>
                  <th>Organizations</th>
                  <th>Joined</th>
                  <th>Last active</th>
                </tr>
              </thead>
              <tbody>
                {data.items.map((u) => (
                  <tr key={u.id}>
                    <td>
                      <div className="flex items-center gap-3">
                        <Avatar name={userLabel(u)} />
                        <div>
                          <div className="font-medium flex items-center gap-2">
                            <Link to={`/admin/users/${u.id}`} className="text-inherit">{userLabel(u)}</Link>
                            {!u.emailVerified && <StatusPill tone="warn">Unverified email</StatusPill>}
                          </div>
                          {u.displayName && <div className="text-fg-3 text-[12px] font-mono mt-[2px]">{u.email}</div>}
                        </div>
                      </div>
                    </td>
                    <td><span className={u.platformRole === 'admin' ? 'pill accent' : 'pill'}>{u.platformRole === 'admin' ? 'Admin' : 'User'}</span></td>
                    <td className="text-fg-3 text-[13px]">{u.organizations.map((o) => o.name).join(', ') || 'None'}</td>
                    <td className="font-mono text-fg-3 text-[12px]">{formatDateTime(u.createdAt)}</td>
                    <td className="font-mono text-fg-3 text-[12px]">{u.lastActiveAt ? formatRelative(u.lastActiveAt) : 'Never'}</td>
                  </tr>
                ))}
              </tbody>
            </table>
          </div>
        )}
        {data && <Pagination label="Users pages" page={page} totalPages={data.totalPages} onPage={(next) => show({ page: next })} />}
      </div>
    </AdminShell>
  );
}
