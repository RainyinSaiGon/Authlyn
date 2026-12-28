import { useCallback, useState } from 'react';
import { Link, useParams } from 'react-router-dom';
import { AdminShell } from '@/components/layout/AdminShell';
import { Avatar } from '@/components/ui/Avatar';
import { Button } from '@/components/ui/Button';
import { EmptyState } from '@/components/ui/EmptyState';
import { Modal } from '@/components/ui/Modal';
import { StatusPill } from '@/components/ui/StatusPill';
import { Tabs } from '@/components/ui/Tabs';
import { adminApi } from '@/features/admin/api/adminApi';
import { LoadError } from '@/features/admin/components/LoadError';
import { SessionsTable } from '@/features/admin/components/SessionsTable';
import { formatDateTime, formatRelative, userLabel } from '@/shared/format';
import { useResource } from '@/shared/hooks/useResource';
import { authErrorMessage, hasStatus } from '@/features/auth/errors';
import { useSession } from '@/features/auth/session';
import type { AdminUserDetail } from '@/shared/types/admin';

export function UserDetail() {
  const { id = '' } = useParams();
  const load = useCallback((signal: AbortSignal) => adminApi.user(id, signal), [id]);
  const { data: user, error, loading, reload } = useResource(load);
  // 400 is an id that isn't a UUID, which can't belong to anyone either.
  const missing = hasStatus(error, 404) || hasStatus(error, 400);

  return (
    <AdminShell active="users" crumbs={['Admin console', 'Users', user ? userLabel(user) : 'User']}>
      <div aria-busy={loading}>
        {!user && loading && <h1 className="m-0 text-[28px] font-medium">Loading user…</h1>}
        {missing && (
          <>
            <h1 className="m-0 mb-[18px] text-[28px] font-medium">User</h1>
            <EmptyState
              title="User not found"
              body="This account doesn't exist or was deleted."
              action={<Link to="/admin/users" className="text-accent">Back to users</Link>}
            />
          </>
        )}
        {error !== undefined && !missing && (
          <>
            {!user && <h1 className="m-0 mb-[18px] text-[28px] font-medium">User</h1>}
            <LoadError error={error} what="this user" onRetry={reload} />
          </>
        )}
        {user && <UserProfile user={user} onChanged={reload} />}
      </div>
    </AdminShell>
  );
}

function UserProfile({ user, onChanged }: { user: AdminUserDetail; onChanged: () => void }) {
  const [tab, setTab] = useState('Overview');
  const [turningOff, setTurningOff] = useState(false);
  // Admins turn off their own on their Security page, with a code.
  const isMe = useSession()?.userId === user.id;

  const identity = [
    ['USER ID', user.id],
    ['EMAIL', user.email || 'None'],
    ['EMAIL VERIFIED', user.emailVerified ? 'Yes' : 'No'],
    ['SIGN-IN METHODS', user.signInMethods.join(', ') || 'None'],
    ['TWO-STEP SIGN-IN', user.twoStepSignIn ? 'On' : 'Off'],
    ['JOINED', formatDateTime(user.createdAt)],
    ['LAST ACTIVE', user.lastActiveAt ? formatRelative(user.lastActiveAt) : 'Never'],
  ];

  return (
    <>
      <div className="flex items-center gap-5 mb-[26px]">
        <Avatar name={userLabel(user)} size="xl" />
        <div>
          <h1 className="m-0 text-[28px] font-medium tracking-[-0.01em] flex items-center gap-3">
            {userLabel(user)}
            {user.platformRole === 'admin' && <StatusPill tone="accent">Platform admin</StatusPill>}
          </h1>
          <div className="font-mono text-fg-3 text-[12.5px] mt-1">{user.email || user.id}</div>
        </div>
      </div>

      <Tabs label="User details" options={['Overview', 'Sessions']} value={tab} onChange={setTab}>
        <div className="mt-[18px]">
          {tab === 'Overview' && (
            <div className="grid xl:grid-cols-[1.6fr_1fr] gap-[14px]">
              <div className="glass p-[22px]">
                <h2 className="m-0 text-[16px] font-semibold mb-[16px]">Identity</h2>
                <dl className="grid grid-cols-2 gap-[18px] m-0">
                  {identity.map(([label, value]) => (
                    <div key={label}>
                      <dt className="cap">{label}</dt>
                      <dd className="m-0 font-mono text-fg-bright text-[13px] mt-1 break-all">{value}</dd>
                    </div>
                  ))}
                </dl>
                {user.twoStepSignIn && !isMe && (
                  <Button variant="danger" size="sm" className="mt-[18px]" onClick={() => setTurningOff(true)}>
                    Turn off two-step sign-in
                  </Button>
                )}
              </div>
              <div className="glass p-[22px]">
                <h2 className="m-0 text-[16px] font-semibold mb-[14px]">Organizations</h2>
                {user.organizations.length === 0 && <p className="m-0 text-fg-3 text-[13px]">Not in any organization.</p>}
                <ul className="m-0 p-0 list-none">
                  {user.organizations.map((o) => (
                    <li key={o.id} className="flex items-center justify-between py-[8px] text-[13px]">
                      <span>{o.name} <span className="font-mono text-fg-3 text-[12px]">{o.slug}</span></span>
                      <span className="pill">{o.membership === 'admin' ? 'Admin' : 'Member'}</span>
                    </li>
                  ))}
                </ul>
              </div>
            </div>
          )}
          {tab === 'Sessions' && (user.sessions.length > 0
            ? <SessionsTable sessions={user.sessions} onRevoked={onChanged} />
            : <EmptyState title="No active sessions" body="This user isn't signed in anywhere." />
          )}
        </div>
      </Tabs>
      {turningOff && (
        <TurnOffTwoStepModal
          user={user}
          onClose={() => setTurningOff(false)}
          onDone={() => {
            setTurningOff(false);
            onChanged();
          }}
        />
      )}
    </>
  );
}

function TurnOffTwoStepModal({ user, onClose, onDone }: {
  user: AdminUserDetail;
  onClose: () => void;
  onDone: () => void;
}) {
  const [working, setWorking] = useState(false);
  const [error, setError] = useState<string | null>(null);

  const turnOff = async () => {
    setWorking(true);
    setError(null);
    try {
      await adminApi.turnOffTwoStepSignIn(user.id);
      onDone();
    } catch (failure) {
      setError(authErrorMessage(failure, { 403: 'Your account no longer has admin access.' }));
      setWorking(false);
    }
  };

  return (
    <Modal
      title="Turn off two-step sign-in?"
      subtitle={`${userLabel(user)} will sign in without a code until they set it up again. Do this only if you are sure who asked.`}
      onClose={onClose}
      actions={
        <>
          <Button variant="ghost" size="sm" onClick={onClose}>Cancel</Button>
          <Button variant="danger" size="sm" disabled={working} onClick={turnOff}>
            {working ? 'Turning off…' : 'Turn off'}
          </Button>
        </>
      }
    >
      {error && <p role="alert" className="text-danger-soft text-[13px] m-0">{error}</p>}
    </Modal>
  );
}
