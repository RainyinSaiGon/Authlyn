import { Icon } from '@/components/ui/Icon';
import { useCallback, type ReactNode } from 'react';
import { useSearchParams } from 'react-router-dom';
import { AuthShell } from '@/components/layout/AuthShell';
import { Button } from '@/components/ui/Button';
import { oauthApi } from '@/features/auth/api/oauthApi';
import { FormAlert } from '@/features/auth/components/FormAlert';
import { authErrorMessage } from '@/features/auth/errors';
import { AUTHORIZE_URL } from '@/features/auth/oauthFlow';
import { useResource } from '@/shared/hooks/useResource';
import type { ConsentDetails } from '@/shared/types/auth';

/** Asks the user whether an application may have what it requested. The backend redirects here. */
export function Consent() {
  const [params] = useSearchParams();
  const clientId = params.get('client_id') ?? '';
  const scope = params.get('scope') ?? '';
  const state = params.get('state') ?? '';
  const load = useCallback(
    (signal: AbortSignal) => oauthApi.consentDetails(clientId, scope, signal),
    [clientId, scope],
  );
  const { data: details, error } = useResource(load);

  if (error !== undefined || !clientId || !scope || !state) {
    return (
      <AuthShell head="Can't continue" centered>
        <FormAlert>
          {clientId && scope && state
            ? authErrorMessage(error, { 404: 'This application is not available.' })
            : 'This page was opened without a request. Start again from the application.'}
        </FormAlert>
      </AuthShell>
    );
  }
  if (!details) {
    return (
      <AuthShell head="One moment…" centered>
        <p aria-busy className="m-0 text-[13px] text-fg-3 text-center">Loading the request…</p>
      </AuthShell>
    );
  }
  if (!details.signedInAs) {
    return (
      <AuthShell head="You're no longer signed in" centered>
        <p className="m-0 text-[13px] text-fg-2 text-center">
          Go back to {details.client.name} and sign in again.
        </p>
      </AuthShell>
    );
  }
  return <Request details={details} signedInAs={details.signedInAs} state={state} />;
}

function Request({ details, signedInAs, state }: { details: ConsentDetails; signedInAs: string; state: string }) {
  const { client, requestedScopes, previouslyGrantedScopes } = details;
  return (
    <AuthShell head={`Let ${client.name} use your account?`} centered className="w-[488px]">
      <div className="client-id">Client ID <code>{client.clientId}</code></div>
      <p className="m-0 text-[13px] text-fg-2 text-center">
        You are signed in as <strong className="font-medium text-fg-1 break-all">{signedInAs}</strong>.
      </p>

      <div>
        <h2 id="permissions" className="m-0 mb-[10px] text-[13px] font-medium">{client.name} will be able to:</h2>
        <ul aria-labelledby="permissions" className="permissions">
          {requestedScopes.map(({ scope, description }) => (
            <li key={scope}>
              <Icon name={scope === 'email' ? 'mail' : scope === 'profile' ? 'user' : 'key'} size={18} />
              <span>{description}</span>
              {previouslyGrantedScopes.includes(scope) && <span className="text-fg-3"> (already allowed)</span>}
            </li>
          ))}
        </ul>
      </div>

      <p className="text-sm text-fg-2">Only allow access if you recognize this app. You can remove its access later in Connected apps.</p>
      {/* Real forms: the answer is a page load, which the backend ends by going back to the application. */}
      <div className="flex gap-2">
        <AnswerForm clientId={client.clientId} state={state} scopes={[]}>
          <Button type="submit" variant="ghost" className="justify-center w-full">Cancel</Button>
        </AnswerForm>
        <AnswerForm clientId={client.clientId} state={state} scopes={requestedScopes.map((s) => s.scope)}>
          <Button type="submit" className="justify-center w-full">Allow</Button>
        </AnswerForm>
      </div>

      {client.homepageUri && (
        <p className="m-0 text-[12.5px] text-fg-3 text-center">
          <a href={client.homepageUri} target="_blank" rel="noreferrer" className="text-accent no-underline">
            About {client.name}
          </a>
        </p>
      )}
    </AuthShell>
  );
}

/** No scopes means the user declined. */
function AnswerForm({ clientId, state, scopes, children }: {
  clientId: string; state: string; scopes: string[]; children: ReactNode;
}) {
  return (
    <form method="post" action={AUTHORIZE_URL} className="flex-1">
      <input type="hidden" name="client_id" value={clientId} />
      <input type="hidden" name="state" value={state} />
      {scopes.map((scope) => <input key={scope} type="hidden" name="scope" value={scope} />)}
      {children}
    </form>
  );
}
