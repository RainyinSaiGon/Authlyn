import { useCallback, useState } from 'react';
import { AdminShell } from '@/components/layout/AdminShell';
import { adminApi } from '@/features/admin/api/adminApi';
import { AdminList } from '@/features/admin/components/AdminList';
import { UserCell } from '@/features/admin/components/UserCell';
import { ApiKeysTable } from '@/features/auth/components/ApiKeysTable';
import { formatCount, userLabel } from '@/shared/format';
import { useResource } from '@/shared/hooks/useResource';

export function DevApiKeys() {
  const [page, setPage] = useState(0);
  const load = useCallback((signal: AbortSignal) => adminApi.apiKeys(page, signal), [page]);
  const keys = useResource(load);

  return (
    <AdminShell active="keys" crumbs={['Admin console', 'API Keys']} title="API Keys">
      <p role="status" className="mt-0 mb-[18px] text-fg-3 text-[13px]">
        {keys.data && formatCount(keys.data.totalItems, 'API key')}
      </p>
      <AdminList
        what="API keys"
        resource={keys}
        page={page}
        onPage={setPage}
        empty={{ title: 'No API keys on this page', body: 'Users make keys for their scripts on their account page.' }}
      >
        {(items) => (
          <ApiKeysTable
            keys={items}
            owner={{ cell: (key) => <UserCell user={key} />, label: userLabel }}
            revoke={adminApi.revokeApiKey}
            onRevoked={keys.reload}
          />
        )}
      </AdminList>
    </AdminShell>
  );
}
