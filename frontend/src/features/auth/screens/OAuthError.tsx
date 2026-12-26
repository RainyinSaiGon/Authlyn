import { useSearchParams } from 'react-router-dom';
import { AuthShell } from '@/components/layout/AuthShell';

const MESSAGES: Record<string, string> = {
  invalid_request:
    'The application sent a request that Authlyn does not accept. It may not be registered here, or it may be switched off.',
  login_required: 'Your sign-in ended before you answered. Go back to the application and try again.',
};

/**
 * Shown when Authlyn can't tell the application itself, because its address could not be trusted. Only the error
 * code is used; the page never shows text from its URL, which anyone could have written.
 */
export function OAuthError() {
  const [params] = useSearchParams();
  return (
    <AuthShell head="Can't sign you in" centered>
      <p role="alert" className="m-0 text-[13px] text-fg-2 text-center">
        {MESSAGES[params.get('error') ?? ''] ?? 'Something went wrong. Go back to the application and try again.'}
      </p>
      <p className="m-0 text-[12.5px] text-fg-3 text-center">
        If it keeps happening, tell the people who run the application.
      </p>
    </AuthShell>
  );
}
