import { useCallback, useState } from 'react';
import { AdminShell } from '@/components/layout/AdminShell';
import { adminApi } from '@/features/admin/api/adminApi';
import { AdminList } from '@/features/admin/components/AdminList';
import { formatCount, formatDateTime } from '@/shared/format';
import { useResource } from '@/shared/hooks/useResource';

export function Roles() {
  const [page, setPage] = useState(0);
  const load = useCallback((signal: AbortSignal) => adminApi.roles(page, signal), [page]);
  const roles = useResource(load);

  return (
    <AdminShell active="roles" crumbs={['Admin console', 'Roles']} title="Roles">
      <p role="status" className="mt-0 mb-[18px] text-fg-3 text-[13px]">
        {roles.data && formatCount(roles.data.totalItems, 'role')}
      </p>
      <AdminList
        what="roles"
        resource={roles}
        page={page}
        onPage={setPage}
        empty={{ title: 'No roles yet', body: "Roles appear here once an organization's admin creates one." }}
      >
        {(items) => (
          <div className="glass overflow-x-auto">
            <table className="tbl stacked-table">
              <thead>
                <tr>
                  <th>Role</th>
                  <th>Organization</th>
                  <th>Assigned to</th>
                  <th>Created</th>
                </tr>
              </thead>
              <tbody>
                {items.map((r) => (
                  <tr key={r.id}>
                    <td>
                      <div className="font-medium flex flex-wrap items-center gap-2">
                        {r.name}
                        {r.systemRole && <span className="pill">Built in</span>}
                      </div>
                      <div className="text-fg-3 text-[12px] font-mono mt-[2px]">{r.key}</div>
                      {r.description && <div className="text-fg-3 text-[12px] mt-[2px]">{r.description}</div>}
                    </td>
                    <td data-label="Organization" className="text-[13px]">{r.organization.name}</td>
                    <td data-label="Assigned to" className="text-fg-2 text-[13px]">{formatCount(r.assignments, 'member')}</td>
                    <td data-label="Created" className="font-mono text-fg-3 text-[12px]">{formatDateTime(r.createdAt)}</td>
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
