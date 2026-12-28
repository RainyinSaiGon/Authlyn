import { Link } from 'react-router-dom';
import { AuthShell } from '@/components/layout/AuthShell';

export function SSORedirect() {
  return (
    <AuthShell head="Organization sign-in" subhead="Design preview" centered>
      <p className="text-fg-2 text-center">
        SAML sign-in is unavailable. Use your Authlyn account to continue.
      </p>
      <Link to="/auth/sign-in" className="btn btn-primary">Back to sign in</Link>
    </AuthShell>
  );
}
