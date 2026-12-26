import { useCallback, useState } from 'react';
import { AdminShell } from '@/components/layout/AdminShell';
import { Icon } from '@/components/ui/Icon';
import { adminApi } from '@/features/admin/api/adminApi';
import { AdminList } from '@/features/admin/components/AdminList';
import { formatCount, formatDateTime } from '@/features/admin/format';
import { useAdminResource } from '@/features/admin/hooks/useAdminResource';

export function Organizations() {
  const [page, setPage] = useState(0);
  const load = useCallback((signal: AbortSignal) => adminApi.organizations(page, signal), [page]);
  const organizations = useAdminResource(load);

  return (
    <AdminShell active="orgs" crumbs={['Admin console', 'Organizations']} title="Organizations">
      <p role="status" className="mt-0 mb-[18px] text-fg-3 text-[13px]">
        {organizations.data && formatCount(organizations.data.totalItems, 'organization')}
      </p>
      <AdminList
        what="organizations"
        resource={organizations}
        page={page}
        onPage={setPage}
        empty={{ title: 'No organizations yet', body: 'Organizations appear here once a user creates one.' }}
      >
        {(items) => (
          <div className="grid grid-cols-3 gap-[14px]">
            {items.map((o) => (
              <article key={o.id} className="glass p-5 flex flex-col gap-[14px]">
                <div className="flex items-center gap-3">
                  <div aria-hidden="true" className="w-[38px] h-[38px] rounded-[10px] bg-[linear-gradient(135deg,rgba(248,125,73,0.25),rgba(108,208,176,0.15))] flex items-center justify-center text-fg-bright font-semibold text-[14px] border border-border shrink-0">
                    {o.name.charAt(0).toUpperCase()}
                  </div>
                  <div className="min-w-0">
                    <h2 className="m-0 font-medium text-[14px] break-words">{o.name}</h2>
                    <div className="font-mono text-fg-3 text-[11.5px] break-words">{o.slug}</div>
                  </div>
                </div>
                <div className="flex items-center gap-[14px] text-[12px] text-fg-2">
                  <span className="flex items-center gap-1">
                    <Icon name="users" size={12} className="text-fg-3" />
                    {formatCount(o.members, 'member')}
                  </span>
                  <span>{formatCount(o.roles, 'role')}</span>
                </div>
                <div className="text-fg-3 text-[12px] mt-auto">Created {formatDateTime(o.createdAt)}</div>
              </article>
            ))}
          </div>
        )}
      </AdminList>
    </AdminShell>
  );
}
