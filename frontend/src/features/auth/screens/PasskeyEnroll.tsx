import { Link } from 'react-router-dom';
import { AuthShell } from '@/components/layout/AuthShell';
import { Icon } from '@/components/ui/Icon';

export function PasskeyEnroll() {
  return (
    <AuthShell head="Passkeys" subhead="Design preview" centered>
      <div className="flex justify-center">
        <Icon name="passkey" size={44} className="text-accent" />
      </div>
      <p className="text-fg-2 text-center">
        Passkey enrollment is unavailable. You can add an authenticator app under Security after signing in.
      </p>
      <Link to="/auth/sign-in" className="btn btn-primary">Back to sign in</Link>
    </AuthShell>
  );
}
