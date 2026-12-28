import { useRef, useState, type ReactNode } from 'react';
import { Icon } from '@/components/ui/Icon';

/** Inline disclosure, so mobile navigation never obscures the focused control. */
export function NavToggle({ id, label, children }: { id: string; label: string; children: ReactNode }) {
  const [open, setOpen] = useState(false);
  const trigger = useRef<HTMLButtonElement>(null);
  return (
    <div className="navigation" onKeyDown={event => {
      if (open && event.key === 'Escape') {
        setOpen(false);
        trigger.current?.focus();
      }
    }}>
      <button type="button" className="nav-toggle btn btn-ghost" aria-controls={id}
        aria-expanded={open} ref={trigger} onClick={() => setOpen(!open)}>
        <Icon name={open ? 'x' : 'logs'} />{label}
      </button>
      <div id={id} className={open ? 'menu-items open' : 'menu-items'} onClick={event => {
        if (event.target instanceof Element && event.target.closest('a')) setOpen(false);
      }}>
        {children}
      </div>
    </div>
  );
}
