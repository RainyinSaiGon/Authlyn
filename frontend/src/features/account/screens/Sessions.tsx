import { useCallback, useState } from 'react';
import { Link } from 'react-router-dom';
import { AccountShell } from '@/components/layout/AccountShell';
import { Button } from '@/components/ui/Button';
import { Icon } from '@/components/ui/Icon';
import { Modal } from '@/components/ui/Modal';
import { StatusPill } from '@/components/ui/StatusPill';
import { SignOutButton } from '@/features/account/components/SignOutButton';
import { accountApi } from '@/features/auth/api/accountApi';
import { authErrorMessage } from '@/features/auth/errors';
import { describeUserAgent, formatDateTime, formatRelative } from '@/shared/format';
import { useResource } from '@/shared/hooks/useResource';
import type { AccountSession } from '@/shared/types/auth';

const deviceName = (session: AccountSession) =>
  session.userAgent ? describeUserAgent(session.userAgent) : 'Unknown device';

const isMobile = (session: AccountSession) => /iPhone|iPad|Android/.test(session.userAgent ?? '');

type Confirming = AccountSession | 'others';

export function Sessions() {
  const load = useCallback((signal: AbortSignal) => accountApi.sessions(signal), []);
  const { data: sessions, error, loading, reload } = useResource(load);
  const [confirming, setConfirming] = useState<Confirming | null>(null);

  return (
    <AccountShell active="sessions">
      <div className="flex items-end justify-between mb-[22px]">
        <div>
          <p className="eye">SESSIONS</p>
          <h1 className="text-[32px] font-medium tracking-[-0.01em] m-0 mt-2">
            {sessions ? `${sessions.length} active` : 'Your active'}{' '}
            <span className="font-display italic text-mint font-normal">
              {sessions?.length === 1 ? 'session' : 'sessions'}
            </span>
          </h1>
        </div>
        {sessions?.some((s) => !s.current) && (
          <Button variant="danger" icon="x" onClick={() => setConfirming('others')}>Sign out all others</Button>
        )}
      </div>

      {error !== undefined && (
        <div role="alert" className="glass p-[22px] flex items-center gap-4 text-[13.5px] mb-[18px]">
          <span>We couldn't load your sessions.</span>
          <Button variant="ghost" size="sm" icon="refresh" onClick={reload}>Try again</Button>
        </div>
      )}
      <div aria-busy={loading}>
        {!sessions && loading && <p className="text-fg-3 text-[13px]">Loading…</p>}
        {sessions && (
          <ul aria-label="Active sessions" className="glass overflow-hidden list-none m-0 p-0">
            {sessions.map((s) => (
              <li key={s.id} className="flex items-center gap-[18px] px-[22px] py-[18px] border-b border-border last:border-b-0">
                <div className="w-[40px] h-[40px] rounded-[10px] bg-white/[0.04] border border-border flex items-center justify-center shrink-0">
                  <Icon name={isMobile(s) ? 'device' : 'desktop'} size={18} />
                </div>
                <div className="flex-1">
                  <div className="text-[14.5px] font-medium flex items-center gap-[10px]">
                    {deviceName(s)}
                    {s.current && <StatusPill tone="ok">This device</StatusPill>}
                  </div>
                  <div className="text-fg-3 text-[12px] font-mono mt-[3px]">
                    signed in {formatDateTime(s.createdAt)} · last active {formatRelative(s.lastSeenAt)}
                  </div>
                </div>
                {s.current ? <SignOutButton size="sm" label="Sign out of this device" /> : (
                  <Button
                    variant="ghost"
                    size="sm"
                    aria-label={`Sign out ${deviceName(s)}, signed in ${formatDateTime(s.createdAt)}`}
                    onClick={() => setConfirming(s)}
                  >
                    Sign out
                  </Button>
                )}
              </li>
            ))}
          </ul>
        )}
      </div>
      <p className="text-fg-3 text-[12.5px] mt-[14px]">
        Don't recognize a session? Sign it out, then{' '}
        <Link to="/auth/forgot-password" className="text-accent">reset your password</Link>.
      </p>

      {confirming && (
        <ConfirmSignOut
          target={confirming}
          onClose={() => setConfirming(null)}
          onDone={() => {
            setConfirming(null);
            reload();
          }}
        />
      )}
    </AccountShell>
  );
}

function ConfirmSignOut({ target, onClose, onDone }: { target: Confirming; onClose: () => void; onDone: () => void }) {
  const [working, setWorking] = useState(false);
  const [error, setError] = useState<string | null>(null);
  const others = target === 'others';

  const confirm = async () => {
    setWorking(true);
    setError(null);
    try {
      await (others ? accountApi.logoutOthers() : accountApi.revokeSession(target.id));
      onDone();
    } catch (failure) {
      setError(authErrorMessage(failure));
      setWorking(false);
    }
  };

  return (
    <Modal
      title={others ? 'Sign out all other sessions?' : `Sign out ${deviceName(target)}?`}
      subtitle={others
        ? 'Every session except this one will have to sign in again.'
        : 'That session ends now and will have to sign in again.'}
      onClose={onClose}
      actions={
        <>
          <Button variant="ghost" size="sm" onClick={onClose}>Cancel</Button>
          <Button variant="danger" size="sm" disabled={working} onClick={confirm}>
            {working ? 'Signing out…' : others ? 'Sign out others' : 'Sign out'}
          </Button>
        </>
      }
    >
      {error && <p role="alert" className="text-danger-soft text-[13px] m-0">{error}</p>}
    </Modal>
  );
}
