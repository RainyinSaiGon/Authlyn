import { useState } from 'react';
import { useNavigate } from 'react-router-dom';
import { Button } from '@/components/ui/Button';
import { signOut } from '@/features/auth/api/accountApi';

/** Signs out of this device and goes to the sign-in page. */
export function SignOutButton({ size, label }: { size?: 'sm'; label?: string }) {
  const navigate = useNavigate();
  const [signingOut, setSigningOut] = useState(false);
  return (
    <Button
      variant="ghost"
      size={size}
      icon="x"
      disabled={signingOut}
      aria-label={label}
      onClick={async () => {
        setSigningOut(true);
        await signOut();
        navigate('/auth/sign-in', { replace: true });
      }}
    >
      {signingOut ? 'Signing out…' : 'Sign out'}
    </Button>
  );
}
