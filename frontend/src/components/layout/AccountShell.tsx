import { Brand } from './Brand';
import { NavToggle } from './NavToggle';
import { hasScope } from '@/features/auth/accessToken';
import { useSession } from '@/features/auth/session';
import { MAIN_CONTENT_ID, SkipLink } from './SkipLink';
import { SampleDataNotice } from './SampleDataNotice';
import type { ReactNode } from 'react';
import { Link } from 'react-router-dom';
import { Icon } from '@/components/ui/Icon';
import type { IconName } from '@/components/ui/Icon';

export type AccountNavId = 'profile' | 'security' | 'sessions' | 'apps' | 'keys';

interface AccountShellProps {
  active: AccountNavId;
  /** Set on screens that are still mockups. */
  sampleData?: boolean;
  children: ReactNode;
}

const NAV: { id: AccountNavId; label: string; path: string; icon: IconName }[] = [
  { id: 'profile',       label: 'Profile',        path: '/account/profile',       icon: 'user'     },
  { id: 'security',      label: 'Security',        path: '/account/security',      icon: 'shield'   },
  { id: 'sessions',      label: 'Sessions',        path: '/account/sessions',      icon: 'activity' },
  { id: 'apps',          label: 'Connected apps',  path: '/account/apps',          icon: 'app'      },
  { id: 'keys',          label: 'API keys',        path: '/account/keys',          icon: 'key'      },
];

export function AccountShell({ active, sampleData = false, children }: AccountShellProps) {
  const session = useSession();
  const admin = session && hasScope(session.accessToken, 'admin');
  return (
    <div className="account">
      <SkipLink />
      <header className="account-header">
        <Brand />
        {admin && <Link className="btn btn-ghost" to="/admin">Admin console <Icon name="arrowR" /></Link>}
      </header>
      <div className="account-layout">
        <NavToggle id="account-menu" label="Account settings">
          <nav aria-label="Account">
            <p className="cap">Account settings</p>
            {NAV.map(item => (
              <Link key={item.id} to={item.path} aria-current={active === item.id ? 'page' : undefined}>
                <Icon name={item.icon} size={17} />{item.label}
              </Link>
            ))}
          </nav>
        </NavToggle>
        <main id={MAIN_CONTENT_ID} tabIndex={-1} className="account-content outline-none">
          {sampleData && <SampleDataNotice />}
          {children}
        </main>
      </div>
    </div>
  );
}
