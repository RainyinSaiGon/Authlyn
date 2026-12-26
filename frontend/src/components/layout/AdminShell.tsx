import { MAIN_CONTENT_ID, SkipLink } from './SkipLink';
import type { ReactNode } from 'react';
import { Sidebar } from './Sidebar';
import { AppBar } from './AppBar';
import type { NavGroup } from './Sidebar';
import { Link } from 'react-router-dom';
import { Avatar } from '@/components/ui/Avatar';
import { StatusPill } from '@/components/ui/StatusPill';
import { useCurrentUser } from '@/features/auth/hooks/useCurrentUser';

const ADMIN_NAV: NavGroup[] = [
  {
    items: [
      { id: 'overview', label: 'Overview', icon: 'home', path: '/admin' },
    ],
  },
  {
    title: 'People',
    items: [
      { id: 'users',  label: 'Users',         icon: 'users',    path: '/admin/users' },
      { id: 'roles',  label: 'Roles',          icon: 'shield',   path: '/admin/roles' },
      { id: 'orgs',   label: 'Organizations',  icon: 'building', path: '/admin/orgs' },
    ],
  },
  {
    title: 'Apps',
    items: [
      { id: 'apps', label: 'Applications', icon: 'app', path: '/admin/apps' },
    ],
  },
  {
    title: 'Security',
    items: [
      { id: 'sessions', label: 'Sessions',  icon: 'activity', path: '/admin/sessions' },
      { id: 'audit',    label: 'Audit Log', icon: 'logs',     path: '/admin/audit' },
    ],
  },
  {
    title: 'Developer',
    items: [
      { id: 'keys',     label: 'API Keys',  icon: 'key',     path: '/admin/keys' },
      { id: 'webhooks', label: 'Webhooks',  icon: 'webhook', path: '/admin/webhooks' },
      { id: 'jwks',     label: 'JWKS',      icon: 'code',    path: '/admin/jwks' },
      { id: 'logs',     label: 'Logs',      icon: 'logs',    path: '/admin/logs' },
    ],
  },
  {
    title: 'Config',
    items: [
      { id: 'settings', label: 'Settings', icon: 'settings', path: '/admin/settings' },
    ],
  },
];

function SignedInUser() {
  const current = useCurrentUser();
  if (current.status !== 'ready') return null;
  const { displayName, email } = current.user;
  return (
    <div className="flex items-center gap-[10px]">
      <Avatar name={displayName || email} size="md" />
      <div className="leading-[1.3] min-w-0">
        <div className="text-[13px] font-medium truncate">{displayName || email}</div>
        <Link to="/account/profile" className="p-0! text-[11.5px] text-fg-3">Your account</Link>
      </div>
    </div>
  );
}

interface AdminShellProps {
  active: string;
  crumbs?: string[];
  title?: string;
  actions?: ReactNode;
  /** Set on screens that are still mockups, so nobody mistakes their contents for real data. */
  sampleData?: boolean;
  children: ReactNode;
}

export function AdminShell({ active, crumbs, title, actions, sampleData = false, children }: AdminShellProps) {
  return (
    <div className="app">
      <SkipLink />
      <Sidebar nav={ADMIN_NAV} active={active} footer={<SignedInUser />} />
      <main id={MAIN_CONTENT_ID} tabIndex={-1} className="appmain outline-none">
        <AppBar crumbs={crumbs} title={title} actions={actions} />
        <div className="appbody">
          {sampleData && (
            <p className="mt-0 mb-[18px] flex items-center gap-[10px] text-[13px] text-fg-2">
              <StatusPill tone="warn">Sample data</StatusPill>
              This page isn't connected yet. Nothing on it is real.
            </p>
          )}
          {children}
        </div>
      </main>
    </div>
  );
}
