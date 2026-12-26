import { useState } from 'react';
import { Link } from 'react-router-dom';
import { Avatar } from '@/components/ui/Avatar';
import { Button } from '@/components/ui/Button';
import { Modal } from '@/components/ui/Modal';
import { StatusPill } from '@/components/ui/StatusPill';
import { adminApi } from '@/features/admin/api/adminApi';
import { describeUserAgent, formatDateTime, formatRelative, userLabel } from '@/features/admin/format';
import { sessionIdOf } from '@/features/auth/accessToken';
import { authErrorMessage } from '@/features/auth/errors';
import { useSession } from '@/features/auth/session';
import type { AdminSession } from '@/shared/types/admin';

interface SessionsTableProps {
  sessions: AdminSession[];
  /** Leave out on a page that is already about one user. */
  showUser?: boolean;
  onRevoked: () => void;
}

export function SessionsTable({ sessions, showUser = false, onRevoked }: SessionsTableProps) {
  const accessToken = useSession()?.accessToken;
  const currentSessionId = accessToken ? sessionIdOf(accessToken) : undefined;
  const [target, setTarget] = useState<AdminSession | null>(null);

  return (
    <>
      <div className="glass overflow-x-auto">
        <table className="tbl">
          <thead>
            <tr>
              {showUser && <th>User</th>}
              <th>Browser · OS</th>
              <th>Signed in</th>
              <th>Last active</th>
              <th>Expires</th>
              <th><span className="sr-only">Actions</span></th>
            </tr>
          </thead>
          <tbody>
            {sessions.map((s) => (
              <tr key={s.id}>
                {showUser && (
                  <td>
                    <div className="flex items-center gap-3">
                      <Avatar name={userLabel(s)} />
                      <div>
                        <Link to={`/admin/users/${s.userId}`} className="font-medium text-inherit">{userLabel(s)}</Link>
                        {s.displayName && <div className="text-fg-3 text-[12px] font-mono mt-[2px]">{s.email}</div>}
                      </div>
                    </div>
                  </td>
                )}
                <td title={s.userAgent ?? undefined}>{describeUserAgent(s.userAgent)}</td>
                <td className="font-mono text-fg-3 text-[12px]">{formatDateTime(s.createdAt)}</td>
                <td className="font-mono text-fg-3 text-[12px]">{formatRelative(s.lastSeenAt)}</td>
                <td className="font-mono text-fg-3 text-[12px]">{formatDateTime(s.expiresAt)}</td>
                <td className="text-right">
                  {s.id === currentSessionId ? (
                    <StatusPill tone="ok">This session</StatusPill>
                  ) : (
                    <Button
                      variant="danger"
                      size="sm"
                      aria-label={`Revoke ${userLabel(s)}'s session on ${describeUserAgent(s.userAgent)}`}
                      onClick={() => setTarget(s)}
                    >
                      Revoke
                    </Button>
                  )}
                </td>
              </tr>
            ))}
          </tbody>
        </table>
      </div>
      {target && (
        <RevokeSessionModal
          session={target}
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

function RevokeSessionModal({ session, onClose, onRevoked }: {
  session: AdminSession;
  onClose: () => void;
  onRevoked: () => void;
}) {
  const [revoking, setRevoking] = useState(false);
  const [error, setError] = useState<string | null>(null);

  const revoke = async () => {
    setRevoking(true);
    setError(null);
    try {
      await adminApi.revokeSession(session.id);
      onRevoked();
    } catch (failure) {
      setError(authErrorMessage(failure, { 403: 'Your account no longer has admin access.' }));
      setRevoking(false);
    }
  };

  return (
    <Modal
      title="Revoke this session?"
      subtitle={`${userLabel(session)} will be signed out of ${describeUserAgent(session.userAgent)} and must sign in again.`}
      onClose={onClose}
      actions={
        <>
          <Button variant="ghost" size="sm" onClick={onClose}>Cancel</Button>
          <Button variant="danger" size="sm" disabled={revoking} onClick={revoke}>
            {revoking ? 'Revoking…' : 'Revoke session'}
          </Button>
        </>
      }
    >
      {error && <p role="alert" className="text-danger-soft text-[13px] m-0">{error}</p>}
    </Modal>
  );
}
