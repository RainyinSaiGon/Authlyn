import { useState } from 'react';
import { useForm } from 'react-hook-form';
import { zodResolver } from '@hookform/resolvers/zod';
import { Link, useLocation, useNavigate } from 'react-router-dom';
import { AuthShell } from '@/components/layout/AuthShell';
import { Button } from '@/components/ui/Button';
import { FormTextField } from '@/components/form/FormTextField';
import type { ReturnToState } from '@/components/auth/RequireAuth';
import { authApi } from '@/features/auth/api/authApi';
import { oauthApi } from '@/features/auth/api/oauthApi';
import { socialLoginUrl } from '@/features/auth/api/socialLogin';
import { FormAlert } from '@/features/auth/components/FormAlert';
import { authErrorMessage, safeReturnPath } from '@/features/auth/errors';
import { MFA_PATH, needsSecondStep, type MfaState } from '@/features/auth/mfa';
import { resumeOAuthRequest, useOAuthRequest, withOAuthRequest } from '@/features/auth/oauthFlow';
import { signInSchema, type SignInValues } from '@/features/auth/schemas';
import { saveSession } from '@/features/auth/session';

export function SignIn() {
  const navigate = useNavigate();
  const location = useLocation();
  const returnTo = (location.state as ReturnToState | null)?.from;
  const oauthRequest = useOAuthRequest();
  const [formError, setFormError] = useState<string | null>(null);

  const {
    control,
    handleSubmit,
    formState: { isSubmitting },
  } = useForm<SignInValues>({
    resolver: zodResolver(signInSchema),
    defaultValues: { email: '', password: '' },
  });

  const askForSecondStep = (mfaToken: string) => {
    const state: MfaState = { mfaToken, from: returnTo };
    navigate(withOAuthRequest(MFA_PATH, oauthRequest), { state });
  };

  const onSubmit = async (values: SignInValues) => {
    setFormError(null);
    try {
      if (oauthRequest) {
        const challenge = await oauthApi.startBrowserSession(values);
        if (challenge) askForSecondStep(challenge.mfaToken);
        else resumeOAuthRequest(oauthRequest);
        return;
      }
      const result = await authApi.login(values);
      if (needsSecondStep(result)) {
        askForSecondStep(result.mfaToken);
        return;
      }
      saveSession(result);
      navigate(safeReturnPath(returnTo), { replace: true });
    } catch (error) {
      // 401 never says whether the email exists.
      setFormError(authErrorMessage(error, { 401: 'Email or password is incorrect.' }));
    }
  };

  return (
    <AuthShell head="Sign in" centered>
      <form noValidate onSubmit={handleSubmit(onSubmit)} className="flex flex-col gap-5" aria-label="Sign in">
        {oauthRequest && (
          <p className="m-0 text-[13px] text-fg-2 text-center">You will then go back to the application you came from.</p>
        )}
        {formError && <FormAlert>{formError}</FormAlert>}
        <FormTextField control={control} name="email" label="Email" type="email" autoComplete="username" mono />
        <FormTextField
          control={control}
          name="password"
          label="Password"
          type="password"
          autoComplete="current-password"
        />

        <div className="flex items-center justify-end text-[12.5px]">
          <Link to="/auth/forgot-password" className="text-accent no-underline">Forgot password</Link>
        </div>

        <Button type="submit" className="justify-center w-full" disabled={isSubmitting}>
          {isSubmitting ? 'Signing in…' : 'Sign in'}
        </Button>
      </form>

      <div className="divider">OR CONTINUE WITH</div>

      <div className="flex items-center gap-2">
        <Button variant="ghost" size="sm" icon="passkey" className="flex-1 justify-center">Passkey</Button>
        <Button variant="ghost" size="sm" icon="google" className="flex-1 justify-center" onClick={() => window.location.assign(socialLoginUrl('google', oauthRequest))}>Google</Button>
        <Button variant="ghost" size="sm" icon="github" className="flex-1 justify-center" onClick={() => window.location.assign(socialLoginUrl('github', oauthRequest))}>GitHub</Button>
      </div>

      <p className="text-[12.5px] text-fg-3 text-center m-0">
        No account? <Link to={withOAuthRequest('/auth/sign-up', oauthRequest)} className="text-accent no-underline">Create one</Link>
      </p>
    </AuthShell>
  );
}
