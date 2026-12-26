import { useCallback, useEffect, useState, type ReactNode } from 'react';
import { Link, useSearchParams } from 'react-router-dom';
import type { ReturnToState } from '@/components/auth/RequireAuth';
import { AuthShell } from '@/components/layout/AuthShell';
import { Button } from '@/components/ui/Button';
import { Icon } from '@/components/ui/Icon';
import { accountApi } from '@/features/auth/api/accountApi';
import { FormAlert } from '@/features/auth/components/FormAlert';
import { authErrorMessage, hasStatus } from '@/features/auth/errors';
import { useCurrentUser } from '@/features/auth/hooks/useCurrentUser';
import { useSession } from '@/features/auth/session';

/** With `?token=` (the emailed link) confirms the email; without it, tells the user to check their inbox. */
export function VerifyEmail() {
  const session = useSession();
  const [searchParams, setSearchParams] = useSearchParams();
  // Read the token once, then drop it from the address bar so it doesn't linger in history.
  const [token] = useState(() => searchParams.get('token'));

  useEffect(() => {
    if (searchParams.has('token')) setSearchParams({}, { replace: true });
  }, [searchParams, setSearchParams]);

  if (!session) return <SignInFirst token={token} />;
  return token ? <ConfirmLink token={token} /> : <CheckInbox />;
}

function SignInFirst({ token }: { token: string | null }) {
  const state: ReturnToState | undefined = token
    ? { from: `/auth/verify-email?${new URLSearchParams({ token })}` }
    : undefined;
  return (
    <AuthShell head="Confirm your email" centered>
      <Text>Sign in to the account you created with this email address, and we'll confirm it.</Text>
      <FooterLink to="/auth/sign-in" state={state}>Sign in</FooterLink>
    </AuthShell>
  );
}

function ConfirmLink({ token }: { token: string }) {
  const [outcome, setOutcome] = useState<'pending' | 'done' | { error: unknown }>('pending');

  const confirm = useCallback(
    () => accountApi.verifyEmail(token).then(() => setOutcome('done'), (error: unknown) => setOutcome({ error })),
    [token],
  );
  useEffect(() => {
    void confirm();
  }, [confirm]);

  if (outcome === 'pending') {
    return (
      <AuthShell head="Confirming your email…" centered>
        <p role="status" aria-busy="true" className="m-0 text-fg-2 text-[13.5px]">This only takes a moment.</p>
      </AuthShell>
    );
  }
  if (outcome === 'done') return <Confirmed />;
  if (hasStatus(outcome.error, 400)) {
    return (
      <AuthShell head="This link isn't valid" centered>
        <p role="alert" className="m-0 text-fg-2 text-[13.5px] leading-[1.6]">
          The link has expired, or it was sent to a different account from the one you're signed in to.
        </p>
        <ResendButton />
        <FooterLink to="/account/profile">Go to your account</FooterLink>
      </AuthShell>
    );
  }
  return (
    <AuthShell head="We couldn't confirm your email" centered>
      <FormAlert>{authErrorMessage(outcome.error)}</FormAlert>
      <Button
        className="justify-center w-full"
        onClick={() => {
          setOutcome('pending');
          void confirm();
        }}
      >
        Try again
      </Button>
    </AuthShell>
  );
}

function CheckInbox() {
  const current = useCurrentUser();
  const user = current.status === 'ready' ? current.user : undefined;
  if (user?.emailVerified) return <Confirmed />;

  return (
    <AuthShell
      head={<>Check your <span className="font-display italic text-mint font-normal">inbox</span></>}
      centered
    >
      <div aria-busy={current.status === 'loading'} className="p-[18px] rounded-md text-center border border-dashed border-border">
        <Icon name="mail" size={32} className="text-accent mx-auto" />
        <div className="mt-3 font-mono text-[13px] text-fg-bright break-all">{user?.email ?? 'Your email address'}</div>
        <div className="mt-[6px] text-fg-3 text-[12px]">The link expires after 24 hours</div>
      </div>
      <Text>We sent you a link. Open it to confirm that this address is yours. If you can't find it, check your spam folder.</Text>
      <ResendButton />
      <FooterLink to="/account/profile">Continue to your account</FooterLink>
    </AuthShell>
  );
}

function Confirmed() {
  return (
    <AuthShell head="Email confirmed" centered>
      <p role="status" className="m-0 text-fg-2 text-[13.5px] leading-[1.6]">Thanks. Your email address is confirmed.</p>
      <FooterLink to="/account/profile">Continue to your account</FooterLink>
    </AuthShell>
  );
}

function ResendButton() {
  const [state, setState] = useState<'idle' | 'sending' | 'sent' | { error: unknown }>('idle');

  const resend = () => {
    setState('sending');
    accountApi.resendVerificationEmail().then(() => setState('sent'), (error: unknown) => setState({ error }));
  };

  return (
    <>
      {typeof state === 'object' && (
        <FormAlert>
          {authErrorMessage(state.error, {
            400: 'Your account has no email address to send to.',
            429: 'We already sent you a link. Wait a minute before asking again. You can get up to five a day.',
          })}
        </FormAlert>
      )}
      <p role="status" className="m-0 text-fg-2 text-[13px] text-center empty:hidden">
        {state === 'sent' && 'We sent a new link. Check your inbox.'}
      </p>
      <Button variant="ghost" className="justify-center w-full" disabled={state === 'sending'} onClick={resend}>
        {state === 'sending' ? 'Sending…' : 'Send a new link'}
      </Button>
    </>
  );
}

function Text({ children }: { children: ReactNode }) {
  return <p className="m-0 text-fg-2 text-[13.5px] leading-[1.6]">{children}</p>;
}

function FooterLink({ to, state, children }: { to: string; state?: ReturnToState; children: ReactNode }) {
  return (
    <p className="text-[12.5px] text-fg-3 text-center m-0">
      <Link to={to} state={state} className="text-accent no-underline">{children}</Link>
    </p>
  );
}
