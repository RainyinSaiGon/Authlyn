import { useState } from 'react';
import { zodResolver } from '@hookform/resolvers/zod';
import { useForm } from 'react-hook-form';
import { Link, useLocation, useNavigate } from 'react-router-dom';
import { FormTextField } from '@/components/form/FormTextField';
import { AuthShell } from '@/components/layout/AuthShell';
import { Button } from '@/components/ui/Button';
import { authApi } from '@/features/auth/api/authApi';
import { oauthApi } from '@/features/auth/api/oauthApi';
import { FormAlert } from '@/features/auth/components/FormAlert';
import { authErrorMessage, hasStatus, safeReturnPath } from '@/features/auth/errors';
import type { MfaState } from '@/features/auth/mfa';
import { resumeOAuthRequest, useOAuthRequest, withOAuthRequest } from '@/features/auth/oauthFlow';
import { mfaCodeSchema, type MfaCodeValues } from '@/features/auth/schemas';
import { saveSession } from '@/features/auth/session';

/** The second step of a sign-in. The first step brought the user here with a token that is good for five minutes. */
export function MFAChallenge() {
  const navigate = useNavigate();
  const state = useLocation().state as MfaState | null;
  const oauthRequest = useOAuthRequest();
  const [recovery, setRecovery] = useState(false);
  const [expired, setExpired] = useState(!state?.mfaToken);
  const [formError, setFormError] = useState<string | null>(null);
  const { control, handleSubmit, reset, setError, setFocus, formState: { isSubmitting } } = useForm<MfaCodeValues>({
    resolver: zodResolver(mfaCodeSchema),
    defaultValues: { code: '' },
  });

  if (expired || !state) {
    return (
      <AuthShell head="Sign in again" centered>
        <p role="alert" className="m-0 text-[13px] text-fg-2 text-center">
          There is no sign-in waiting for a code. It may have taken too long.
        </p>
        <p className="text-[12.5px] text-fg-3 text-center m-0">
          <Link to={withOAuthRequest('/auth/sign-in', oauthRequest)} state={{ from: state?.from }} className="text-accent no-underline">
            Back to sign in
          </Link>
        </p>
      </AuthShell>
    );
  }

  const onSubmit = async ({ code }: MfaCodeValues) => {
    setFormError(null);
    const answer = { mfaToken: state.mfaToken, code };
    try {
      if (oauthRequest) {
        await oauthApi.completeMfa(answer);
        resumeOAuthRequest(oauthRequest);
        return;
      }
      saveSession(await authApi.completeMfa(answer));
      navigate(safeReturnPath(state.from), { replace: true });
    } catch (error) {
      if (hasStatus(error, 401)) {
        setExpired(true);
      } else if (hasStatus(error, 403)) {
        setError('code', {
          message: recovery ? 'That code is wrong or was used before' : 'That code is wrong or was used already. Try the next one',
        }, { shouldFocus: true });
      } else {
        setFormError(authErrorMessage(error));
      }
    }
  };

  const switchKind = () => {
    setRecovery(!recovery);
    setFormError(null);
    reset();
    setFocus('code');
  };

  return (
    <AuthShell head={recovery ? 'Use a recovery code' : 'Enter your code'} centered>
      <form noValidate onSubmit={handleSubmit(onSubmit)} className="flex flex-col gap-5" aria-label="Second step">
        {formError && <FormAlert>{formError}</FormAlert>}
        <FormTextField
          control={control}
          name="code"
          label={recovery ? 'Recovery code' : 'Code from your authenticator app'}
          hint={recovery ? 'One of the codes you saved. Each works once.' : 'Six digits. A new one appears every 30 seconds.'}
          autoComplete={recovery ? 'off' : 'one-time-code'}
          inputMode={recovery ? undefined : 'numeric'}
          mono
        />
        <Button type="submit" className="justify-center w-full" disabled={isSubmitting}>
          {isSubmitting ? 'Checking…' : 'Verify'}
        </Button>
      </form>
      <Button variant="ghost" size="sm" className="justify-center" onClick={switchKind}>
        {recovery ? 'Use your authenticator app' : 'Use a recovery code'}
      </Button>
    </AuthShell>
  );
}
