import { useState, type ReactNode } from 'react';
import { Button } from '@/components/ui/Button';
import { Modal } from '@/components/ui/Modal';
import { StatusPill } from '@/components/ui/StatusPill';
import { authErrorMessage, hasStatus } from '@/features/auth/errors';
import { formatDateTime, formatRelative } from '@/shared/format';
import type { ApiKey } from '@/shared/types/auth';

interface ApiKeysTableProps<K extends ApiKey> {
  keys: K[];
  /** For a list with the keys of several people. */
  owner?: { cell: (key: K) => ReactNode; label: (key: K) => string };
  revoke: (id: string) => Promise<void>;
  onRevoked: () => void;
}

export function ApiKeysTable<K extends ApiKey>({ keys, owner, revoke, onRevoked }: ApiKeysTableProps<K>) {
  const [target, setTarget] = useState<K | null>(null);
  const label = (key: K) => (owner ? `${key.name} of ${owner.label(key)}` : key.name);

  return (
    <>
      <div className="glass overflow-x-auto">
        <table className="tbl stacked-table">
          <thead>
            <tr>
              {owner && <th>User</th>}
              <th>Name</th>
              <th>Key</th>
              <th>Can</th>
              <th>Last used</th>
              <th>Expires</th>
              <th><span className="sr-only">Actions</span></th>
            </tr>
          </thead>
          <tbody>
            {keys.map((key) => (
              <tr key={key.id}>
                {owner && <td>{owner.cell(key)}</td>}
                <td className="font-medium">
                  {key.name}
                  <div className="text-fg-3 text-[12px] font-mono mt-[2px]">made {formatDateTime(key.createdAt)}</div>
                </td>
                <td data-label="Key" className="font-mono text-[12px]">{key.prefix}…</td>
                <td data-label="Permissions" className="font-mono text-[12px]">{key.scopes.join(', ')}</td>
                <td data-label="Last used" className="font-mono text-fg-3 text-[12px]">{key.lastUsedAt ? formatRelative(key.lastUsedAt) : 'Never'}</td>
                <td data-label="Expires" className="font-mono text-fg-3 text-[12px]"><Expiry at={key.expiresAt} /></td>
                <td data-label="Action" className="text-right">
                  <Button variant="danger" size="sm" aria-label={`Revoke ${label(key)}`} onClick={() => setTarget(key)}>
                    Revoke
                  </Button>
                </td>
              </tr>
            ))}
          </tbody>
        </table>
      </div>
      {target && (
        <ConfirmRevoke
          label={label(target)}
          revoke={() => revoke(target.id)}
          onClose={() => setTarget(null)}
          onRevoked={() => {
            setTarget(null);
            onRevoked();
          }}
        />
      )}
    </>
  );
}

function Expiry({ at }: { at: string | null }) {
  if (!at) return 'Never';
  if (new Date(at) <= new Date()) return <StatusPill tone="err">Expired</StatusPill>;
  return formatDateTime(at);
}

function ConfirmRevoke({ label, revoke, onClose, onRevoked }: {
  label: string;
  revoke: () => Promise<void>;
  onClose: () => void;
  onRevoked: () => void;
}) {
  const [working, setWorking] = useState(false);
  const [error, setError] = useState<string | null>(null);

  const confirm = async () => {
    setWorking(true);
    setError(null);
    try {
      await revoke();
      onRevoked();
    } catch (failure) {
      // Already gone, for example revoked in another tab.
      if (hasStatus(failure, 404)) return onRevoked();
      setError(authErrorMessage(failure, { 403: 'Your account no longer has access to this.' }));
      setWorking(false);
    }
  };

  return (
    <Modal
      title={`Revoke ${label}?`}
      subtitle="Whatever uses this key stops working at once. This can't be undone."
      onClose={onClose}
      actions={
        <>
          <Button variant="ghost" size="sm" onClick={onClose}>Cancel</Button>
          <Button variant="danger" size="sm" disabled={working} onClick={confirm}>
            {working ? 'Revoking…' : 'Revoke key'}
          </Button>
        </>
      }
    >
      {error && <p role="alert" className="text-danger-soft text-[13px] m-0">{error}</p>}
    </Modal>
  );
}
