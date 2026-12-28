import { Brand } from './Brand';
import { NavToggle } from './NavToggle';
import type { ReactNode } from 'react';
import { Link } from 'react-router-dom';
import { Icon } from '@/components/ui/Icon';

export interface NavItem {
  id: string;
  label: string;
  icon: string;
  path: string;
  count?: string | number;
}

export interface NavGroup {
  title?: string;
  items: NavItem[];
}

interface SidebarProps {
  nav: NavGroup[];
  active: string;
  footer?: ReactNode;
}

export function Sidebar({ nav, active, footer }: SidebarProps) {
  return (
    <aside className="sidebar">
      <Brand />
      <NavToggle label="Menu" id="admin-menu">
        <nav aria-label="Admin">
          {nav.map((group, gi) => (
            <div key={gi}>
              {group.title && <div className="section">{group.title}</div>}
              {group.items.map((item) => (
                <Link
                  key={item.id}
                  to={item.path}
                  aria-current={item.id === active ? 'page' : undefined}
                  className={item.id === active ? 'active' : ''}
                >
                  <Icon name={item.icon as Parameters<typeof Icon>[0]['name']} size={15} />
                  <span>{item.label}</span>
                  {item.count != null && (
                    <span className="ml-auto text-fg-3 text-[11px] font-mono">
                      {item.count}
                    </span>
                  )}
                </Link>
              ))}
            </div>
          ))}
        </nav>
        <div className="foot">
          {footer}
        </div>
      </NavToggle>
    </aside>
  );
}
