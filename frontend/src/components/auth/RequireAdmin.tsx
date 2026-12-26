import type { ReactNode } from 'react';
import { Navigate } from 'react-router-dom';
import { hasScope } from '@/features/auth/accessToken';
import { useSession } from '@/features/auth/session';

/** Shows its children only to platform admins, whose access tokens carry the `admin` scope. */
export function RequireAdmin({ children }: { children: ReactNode }) {
  const session = useSession();
  if (!session || !hasScope(session.accessToken, 'admin')) {
    return <Navigate to="/" replace />;
  }
  return <>{children}</>;
}
