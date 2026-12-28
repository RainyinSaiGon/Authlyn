import { useCallback, useState } from 'react';
import { zodResolver } from '@hookform/resolvers/zod';
import { useController, useForm } from 'react-hook-form';
import { FormTextField } from '@/components/form/FormTextField';
import { AccountShell } from '@/components/layout/AccountShell';
import { Button } from '@/components/ui/Button';
import { CopyButton } from '@/components/ui/CopyButton';
import { Modal } from '@/components/ui/Modal';
import { accountApi } from '@/features/auth/api/accountApi';
import { ApiKeysTable } from '@/features/auth/components/ApiKeysTable';
import { FormAlert } from '@/features/auth/components/FormAlert';
import { authErrorMessage } from '@/features/auth/errors';
import { API_KEY_SCOPES, apiKeySchema, type ApiKeyValues } from '@/features/auth/schemas';
import { useResource } from '@/shared/hooks/useResource';

const EXPIRY = [
  { value: '30', label: 'In 30 days' },
  { value: '90', label: 'In 90 days' },
  { value: '365', label: 'In a year' },
  { value: '', label: 'Never' },
];

export function ApiKeys() {
  const load = useCallback((signal: AbortSignal) => accountApi.apiKeys(signal), []);
  const { data: keys, error, loading, reload } = useResource(load);
  const [creating, setCreating] = useState(false);
  const [created, setCreated] = useState<string | null>(null);

  return (
    <AccountShell active="keys">
      <div className="flex items-end justify-between gap-4 mb-[22px]">
        <div>
          <p className="eye">API KEYS</p>
          <h1 className="text-[32px] font-medium tracking-[-0.01em] m-0 mt-2">
            Keys for <span className="font-display italic text-mint font-normal">your scripts</span>
          </h1>
        </div>
        <Button disabled={!!created} icon="plus" onClick={() => setCreating(true)}>New API key</Button>
      </div>

      {!created && <p className="key-intro">Give each script its own key. Choose only the permissions it needs and set an expiration date.</p>}
      {created && <NewKey value={created} onDone={() => setCreated(null)} />}

      {error !== undefined && (
        <div role="alert" className="glass p-[22px] flex items-center gap-4 text-[13.5px] mb-[18px]">
          <span>We couldn't load your API keys.</span>
          <Button variant="ghost" size="sm" icon="refresh" onClick={reload}>Try again</Button>
        </div>
      )}
      <div aria-busy={loading}>
        {!keys && loading && <p className="text-fg-3 text-[13px]">Loading…</p>}
        {keys?.length === 0 && (
          <p className="glass p-[22px] m-0 text-[13.5px] text-fg-2">
            No keys yet. A key lets a script use your account without signing in.
          </p>
        )}
        {keys && keys.length > 0 && (
          <ApiKeysTable keys={keys} revoke={accountApi.revokeApiKey} onRevoked={reload} />
        )}
      </div>

      {creating && (
        <CreateKey
          onClose={() => setCreating(false)}
          onDone={(key) => {
            setCreating(false);
            setCreated(key);
            reload();
          }}
        />
      )}
    </AccountShell>
  );
}

/** Authlyn keeps only a hash, so this is the one chance to copy the key. */
function NewKey({ value, onDone }: { value: string; onDone: () => void }) {
  const [revealed, setRevealed] = useState(false);
  return (
    <section aria-label="New API key" className="glass p-[22px] mb-[18px]">
      <h2 className="m-0 text-[16px] font-semibold">Copy your key now</h2>
      <p role="status" className="mt-[6px] mb-[14px] text-fg-2 text-[13px]">
        Once you dismiss this message, you cannot retrieve the key. Send it as <code className="font-mono">Authorization: Bearer</code> and keep it secret.
      </p>
      <code className="codeblock block break-all whitespace-pre-wrap">{revealed ? value : '••••••••••••••••'}</code>
      <div className="flex flex-wrap items-center justify-end gap-3 mt-[14px]">
        <Button variant="link" size="sm" onClick={() => setRevealed(!revealed)}>
          {revealed ? 'Hide key' : 'Show key'}
        </Button>
        <CopyButton text={value} failureMessage="Copy failed. Reveal the key and select it to copy manually.">Copy key</CopyButton>
        <Button size="sm" onClick={onDone}>I've copied it</Button>
      </div>
    </section>
  );
}

function CreateKey({ onClose, onDone }: { onClose: () => void; onDone: (key: string) => void }) {
  const [failure, setFailure] = useState<string | null>(null);
  const { control, handleSubmit, register, formState: { isSubmitting } } = useForm<ApiKeyValues>({
    resolver: zodResolver(apiKeySchema),
    defaultValues: { name: '', scopes: ['orgs:read'], expiresInDays: '90' },
  });
  const { field: scopes, fieldState: { error: scopesError } } = useController({ control, name: 'scopes' });

  const onSubmit = async ({ expiresInDays, ...values }: ApiKeyValues) => {
    setFailure(null);
    try {
      const { key } = await accountApi.createApiKey({
        ...values, expiresInDays: expiresInDays ? Number(expiresInDays) : null,
      });
      onDone(key);
    } catch (error) {
      setFailure(authErrorMessage(error, { 409: 'You have 20 keys, which is the most. Revoke one first.' }));
    }
  };

  return (
    <Modal title="New API key" onClose={onClose}>
      <form noValidate onSubmit={handleSubmit(onSubmit)} aria-label="New API key" className="flex flex-col gap-5">
        {failure && <FormAlert>{failure}</FormAlert>}
        <FormTextField control={control} name="name" label="Name" hint="What will use it, such as “Backup script”." />
        <fieldset
          className="scope-list"
          aria-describedby={scopesError ? 'scopes-error' : undefined}
        >
          <legend className="p-0 mb-[10px] text-[13px] font-medium">What it can do as you</legend>
          {API_KEY_SCOPES.map(({ value, label }) => (
            <label key={value} className="flex items-center gap-[10px] text-[13.5px]">
              <input
                type="checkbox"
                className="accent-accent"
                checked={scopes.value.includes(value)}
                onChange={(event) => scopes.onChange(
                  event.target.checked ? [...scopes.value, value] : scopes.value.filter((s) => s !== value),
                )}
              />
              {label}
            </label>
          ))}
          {scopesError && <p id="scopes-error" role="alert" className="m-0 text-danger-soft text-[12.5px]">{scopesError.message}</p>}
        </fieldset>
        <label className="flex flex-col gap-2 text-[13px] font-medium">
          Expires
          <select
            {...register('expiresInDays')}
            className="glass xs p-3 text-fg-1 text-[13px] font-sans font-normal"
          >
            {EXPIRY.map(({ value, label }) => <option key={value} value={value}>{label}</option>)}
          </select>
        </label>
        <div className="flex items-center gap-[10px] justify-end">
          <Button variant="ghost" size="sm" onClick={onClose}>Cancel</Button>
          <Button type="submit" size="sm" disabled={isSubmitting}>{isSubmitting ? 'Making…' : 'Make key'}</Button>
        </div>
      </form>
    </Modal>
  );
}
