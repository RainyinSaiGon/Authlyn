import { Link } from 'react-router-dom';
import { AuthShell } from '@/components/layout/AuthShell';

/** Where users end up when an application signs them out without saying where to go next. */
export function SignedOut() {
  return (
    <AuthShell head="You're signed out" centered>
      <p className="m-0 text-[13px] text-fg-2 text-center">
        You can close this page, or <Link to="/account/sessions" className="text-accent">manage your account</Link>.
      </p>
    </AuthShell>
  );
}
