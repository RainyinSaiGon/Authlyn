import { useCallback, useState } from 'react';
import { AdminShell } from '@/components/layout/AdminShell';
import { EmptyState } from '@/components/ui/EmptyState';
import { adminApi } from '@/features/admin/api/adminApi';
import { LoadError } from '@/features/admin/components/LoadError';
import { Pagination } from '@/features/admin/components/Pagination';
import { SessionsTable } from '@/features/admin/components/SessionsTable';
import { useAdminResource } from '@/features/admin/hooks/useAdminResource';

export function AdminSessions() {
  const [page, setPage] = useState(0);
  const load = useCallback((signal: AbortSignal) => adminApi.sessions(page, signal), [page]);
  const { data, error, loading, reload } = useAdminResource(load);

  return (
    <AdminShell active="sessions" crumbs={['Admin console', 'Sessions']} title="Sessions">
      <p role="status" className="mt-0 mb-[18px] text-fg-3 text-[13px]">
        {data && `${data.totalItems.toLocaleString('en')} active ${data.totalItems === 1 ? 'session' : 'sessions'}`}
      </p>
      {error !== undefined && <LoadError error={error} what="the sessions" onRetry={reload} />}
      <div aria-busy={loading}>
        {!data && loading && <p className="text-fg-3 text-[13px]">Loading…</p>}
        {data?.items.length === 0 && <EmptyState title="No sessions on this page" />}
        {data && data.items.length > 0 && <SessionsTable sessions={data.items} showUser onRevoked={reload} />}
        {data && <Pagination label="Sessions pages" page={page} totalPages={data.totalPages} onPage={setPage} />}
      </div>
    </AdminShell>
  );
}
