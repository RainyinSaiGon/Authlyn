import { useCallback, useState } from 'react';
import { AccountShell } from '@/components/layout/AccountShell';
import { Button } from '@/components/ui/Button';
import { Modal } from '@/components/ui/Modal';
import { accountApi } from '@/features/auth/api/accountApi';
import { authErrorMessage } from '@/features/auth/errors';
import { HttpError } from '@/shared/api/http';
import { formatDateTime } from '@/shared/format';
import { useResource } from '@/shared/hooks/useResource';
import type { AuthorizedApplication } from '@/shared/types/auth';

export function ConnectedApps() {
  const load = useCallback((signal: AbortSignal) => accountApi.authorizedApplications(signal), []);
  const { data: apps, error, loading, reload } = useResource(load);
  const [removing, setRemoving] = useState<AuthorizedApplication | null>(null);

  return (
    <AccountShell active="apps">
      <p className="eye">CONNECTED APPS</p>
      <h1 className="text-[32px] font-medium tracking-[-0.01em] m-0 mt-2 mb-6">
        Apps that can use <span className="font-display italic text-mint font-normal">your account</span>
      </h1>

      {error !== undefined && (
        <div role="alert" className="glass p-[22px] flex items-center gap-4 text-[13.5px] mb-[18px]">
          <span>We couldn't load your connected apps.</span>
          <Button variant="ghost" size="sm" icon="refresh" onClick={reload}>Try again</Button>
        </div>
      )}
      <div aria-busy={loading}>
        {!apps && loading && <p className="text-fg-3 text-[13px]">Loading…</p>}
        {apps?.length === 0 && (
          <p className="glass p-[22px] m-0 text-[13.5px] text-fg-2">
            No apps yet. When you sign in to an app with Authlyn and allow it, it appears here.
          </p>
        )}
        {apps && apps.length > 0 && (
          <ul aria-label="Connected apps" className="glass overflow-hidden list-none m-0 p-0">
            {apps.map((app) => (
              <li key={app.clientId} className="flex items-start gap-[18px] px-[22px] py-[18px] border-b border-border last:border-b-0">
                <div className="flex-1 min-w-0">
                  <h2 className="m-0 text-[14.5px] font-medium">{app.name}</h2>
                  <p className="m-0 mt-[3px] text-fg-3 text-[12px] font-mono">allowed {formatDateTime(app.grantedAt)}</p>
                  <ul aria-label={`What ${app.name} can do`} className="m-0 mt-[10px] pl-[18px] list-disc flex flex-col gap-1 text-[13px] text-fg-2">
                    {app.scopes.map(({ scope, description }) => <li key={scope}>{description}</li>)}
                  </ul>
                </div>
                <Button variant="ghost" size="sm" aria-label={`Remove access for ${app.name}`} onClick={() => setRemoving(app)}>
                  Remove access
                </Button>
              </li>
            ))}
          </ul>
        )}
      </div>

      {removing && (
        <ConfirmRemoval
          app={removing}
          onClose={() => setRemoving(null)}
          onDone={() => {
            setRemoving(null);
            reload();
          }}
        />
      )}
    </AccountShell>
  );
}

function ConfirmRemoval({ app, onClose, onDone }: { app: AuthorizedApplication; onClose: () => void; onDone: () => void }) {
  const [working, setWorking] = useState(false);
  const [error, setError] = useState<string | null>(null);

  const confirm = async () => {
    setWorking(true);
    setError(null);
    try {
      await accountApi.withdrawApplication(app.clientId);
      onDone();
    } catch (failure) {
      // Already removed, for example in another tab.
      if (failure instanceof HttpError && failure.status === 404) return onDone();
      setError(authErrorMessage(failure));
      setWorking(false);
    }
  };

  return (
    <Modal
      title={`Remove access for ${app.name}?`}
      subtitle="It can no longer use your account and has to ask you again. What it already copied stays with it."
      onClose={onClose}
      actions={
        <>
          <Button variant="ghost" size="sm" onClick={onClose}>Cancel</Button>
          <Button variant="danger" size="sm" disabled={working} onClick={confirm}>
            {working ? 'Removing…' : 'Remove access'}
          </Button>
        </>
      }
    >
      {error && <p role="alert" className="text-danger-soft text-[13px] m-0">{error}</p>}
    </Modal>
  );
}
