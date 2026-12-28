import type { ReactNode } from 'react';
import { Brand } from './Brand';
import { Icon } from '@/components/ui/Icon';

interface AuthShellProps {
  head: ReactNode;
  subhead?: string;
  centered?: boolean;
  className?: string;
  children: ReactNode;
}

export function AuthShell({ head, subhead, centered = false, className = 'w-[428px]', children }: AuthShellProps) {
  return (
    <main className="auth-stage">
      <Brand />
      <div className={`glass auth-panel ${className}`}>
        <div className={centered ? 'text-center' : undefined}>
          {subhead && <p className="eye">{subhead}</p>}
          <h1>{head}</h1>
        </div>
        {children}
      </div>
      <span className="auth-note"><Icon name="lock" size={14} /> Secured by Authlyn</span>
    </main>
  );
}
