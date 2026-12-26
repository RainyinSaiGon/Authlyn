import { useCallback, useState } from 'react';
import { zodResolver } from '@hookform/resolvers/zod';
import { useController, useForm } from 'react-hook-form';
import { FormTextField } from '@/components/form/FormTextField';
import { AccountShell } from '@/components/layout/AccountShell';
import { Button } from '@/components/ui/Button';
import { CopyButton } from '@/components/ui/CopyButton';
import { Modal } from '@/components/ui/Modal';
import { accountApi } from '@/features/auth/api/accountApi';
import { FormAlert } from '@/features/auth/components/FormAlert';
import { authErrorMessage, hasStatus } from '@/features/auth/errors';
import { API_KEY_SCOPES, apiKeySchema, type ApiKeyValues } from '@/features/auth/schemas';
import { formatDateTime, formatRelative } from '@/shared/format';
import { useResource } from '@/shared/hooks/useResource';
import type { ApiKey } from '@/shared/types/auth';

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
  const [revoking, setRevoking] = useState<ApiKey | null>(null);

  return (
    <AccountShell active="keys">
      <div className="flex items-end justify-between gap-4 mb-[22px]">
        <div>
          <p className="eye">API KEYS</p>
          <h1 className="text-[32px] font-medium tracking-[-0.01em] m-0 mt-2">
            Keys for <span className="font-display italic text-mint font-normal">your scripts</span>
          </h1>
        </div>
        <Button icon="plus" onClick={() => setCreating(true)}>New API key</Button>
      </div>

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
        {keys && keys.length > 0 && <KeyTable keys={keys} onRevoke={setRevoking} />}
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
      {revoking && (
        <ConfirmRevoke
          apiKey={revoking}
          onClose={() => setRevoking(null)}
          onDone={() => {
            setRevoking(null);
            reload();
          }}
        />
      )}
    </AccountShell>
  );
}

function KeyTable({ keys, onRevoke }: { keys: ApiKey[]; onRevoke: (key: ApiKey) => void }) {
  return (
    <div className="glass overflow-x-auto">
      <table className="tbl">
        <thead>
          <tr>
            <th>Name</th>
            <th>Key</th>
            <th>Can</th>
            <th>Last used</th>
            <th>Expires</th>
            <th><span className="sr-only">Actions</span></th>
          </tr>
        </thead>
        <tbody>
          {keys.map((key) => (
            <tr key={key.id}>
              <td className="font-medium">
                {key.name}
                <div className="text-fg-3 text-[12px] font-mono mt-[2px]">made {formatDateTime(key.createdAt)}</div>
              </td>
              <td className="font-mono text-[12px]">{key.prefix}…</td>
              <td className="font-mono text-[12px]">{key.scopes.join(', ')}</td>
              <td className="font-mono text-fg-3 text-[12px]">{key.lastUsedAt ? formatRelative(key.lastUsedAt) : 'Never'}</td>
              <td className="font-mono text-fg-3 text-[12px]"><Expiry at={key.expiresAt} /></td>
              <td className="text-right">
                <Button variant="danger" size="sm" aria-label={`Revoke ${key.name}`} onClick={() => onRevoke(key)}>
                  Revoke
                </Button>
              </td>
            </tr>
          ))}
        </tbody>
      </table>
    </div>
  );
}

function Expiry({ at }: { at: string | null }) {
  if (!at) return 'Never';
  if (new Date(at) <= new Date()) return <span className="pill err">Expired</span>;
  return formatDateTime(at);
}

/** Authlyn keeps only a hash, so this is the one chance to copy the key. */
function NewKey({ value, onDone }: { value: string; onDone: () => void }) {
  return (
    <section aria-label="New API key" className="glass p-[22px] mb-[18px]">
      <h2 className="m-0 text-[16px] font-semibold">Copy your key now</h2>
      <p role="status" className="mt-[6px] mb-[14px] text-fg-2 text-[13px]">
        It won't be shown again. Send it as <code className="font-mono">Authorization: Bearer</code> and keep it secret.
      </p>
      <code className="codeblock block break-all whitespace-pre-wrap">{value}</code>
      <div className="flex items-center justify-end gap-3 mt-[14px]">
        <CopyButton text={value}>Copy key</CopyButton>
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
          className="m-0 p-0 border-0 flex flex-col gap-[10px]"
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
            className="glass xs p-[8px_12px] text-fg-1 text-[13px] font-sans font-normal [&>option]:text-black"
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

function ConfirmRevoke({ apiKey, onClose, onDone }: { apiKey: ApiKey; onClose: () => void; onDone: () => void }) {
  const [working, setWorking] = useState(false);
  const [error, setError] = useState<string | null>(null);

  const confirm = async () => {
    setWorking(true);
    setError(null);
    try {
      await accountApi.revokeApiKey(apiKey.id);
      onDone();
    } catch (failure) {
      // Already revoked, for example in another tab.
      if (hasStatus(failure, 404)) return onDone();
      setError(authErrorMessage(failure));
      setWorking(false);
    }
  };

  return (
    <Modal
      title={`Revoke ${apiKey.name}?`}
      subtitle="Whatever uses this key stops working at once. This can't be undone."
      onClose={onClose}
      actions={
        <>
          <Button variant="ghost" size="sm" onClick={onClose}>Cancel</Button>
          <Button variant="danger" size="sm" disabled={working} onClick={confirm}>
            {working ? 'Revoking…' : 'Revoke key'}
          </Button>
        </>
      }
    >
      {error && <p role="alert" className="text-danger-soft text-[13px] m-0">{error}</p>}
    </Modal>
  );
}
