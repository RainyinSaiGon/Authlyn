import { useCallback, useState } from 'react';
import { AdminShell } from '@/components/layout/AdminShell';
import { adminApi } from '@/features/admin/api/adminApi';
import { AdminList } from '@/features/admin/components/AdminList';
import { SessionsTable } from '@/features/admin/components/SessionsTable';
import { formatCount } from '@/features/admin/format';
import { useAdminResource } from '@/features/admin/hooks/useAdminResource';

export function AdminSessions() {
  const [page, setPage] = useState(0);
  const load = useCallback((signal: AbortSignal) => adminApi.sessions(page, signal), [page]);
  const sessions = useAdminResource(load);

  return (
    <AdminShell active="sessions" crumbs={['Admin console', 'Sessions']} title="Sessions">
      <p role="status" className="mt-0 mb-[18px] text-fg-3 text-[13px]">
        {sessions.data && formatCount(sessions.data.totalItems, 'active session')}
      </p>
      <AdminList what="sessions" resource={sessions} page={page} onPage={setPage} empty={{ title: 'No sessions on this page' }}>
        {(items) => <SessionsTable sessions={items} showUser onRevoked={sessions.reload} />}
      </AdminList>
    </AdminShell>
  );
}
