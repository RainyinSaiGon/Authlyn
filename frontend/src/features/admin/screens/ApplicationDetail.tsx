import { useCallback, useState } from 'react';
import { zodResolver } from '@hookform/resolvers/zod';
import { useForm } from 'react-hook-form';
import { Link, useNavigate, useParams } from 'react-router-dom';
import { AdminShell } from '@/components/layout/AdminShell';
import { Button } from '@/components/ui/Button';
import { EmptyState } from '@/components/ui/EmptyState';
import { Modal } from '@/components/ui/Modal';
import { StatusPill } from '@/components/ui/StatusPill';
import { adminApi } from '@/features/admin/api/adminApi';
import { applicationSchema, KINDS, kindOf, lines, signsUsersIn, type ApplicationValues } from '@/features/admin/applications';
import { ApplicationFields } from '@/features/admin/components/ApplicationFields';
import { LoadError } from '@/features/admin/components/LoadError';
import { NewSecret } from '@/features/admin/components/NewSecret';
import { FormAlert } from '@/features/auth/components/FormAlert';
import { authErrorMessage, hasStatus } from '@/features/auth/errors';
import { formatDateTime } from '@/shared/format';
import { useResource } from '@/shared/hooks/useResource';
import type { OAuthClient } from '@/shared/types/admin';

const failureMessage = (error: unknown) => authErrorMessage(error, {
  400: 'These details were not accepted. Check them and try again.',
  403: 'Your account no longer has admin access.',
  404: 'This application was deleted.',
});

export function ApplicationDetail() {
  const { clientId = '' } = useParams();
  const load = useCallback((signal: AbortSignal) => adminApi.application(clientId, signal), [clientId]);
  const { data: application, error, loading, reload } = useResource(load);
  const missing = hasStatus(error, 404);

  return (
    <AdminShell
      active="apps"
      crumbs={['Admin console', 'Applications', application?.name ?? 'Application']}
      title={application?.name ?? 'Application'}
    >
      <div aria-busy={loading}>
        {!application && loading && <p className="text-fg-3 text-[13px]">Loading…</p>}
        {missing && (
          <EmptyState
            title="Application not found"
            body="It doesn't exist or was deleted."
            action={<Link to="/admin/apps" className="text-accent">Back to applications</Link>}
          />
        )}
        {error !== undefined && !missing && <LoadError error={error} what="this application" onRetry={reload} />}
        {application && !missing && <Application key={application.clientId} application={application} onChanged={reload} />}
      </div>
    </AdminShell>
  );
}

function Application({ application, onChanged }: { application: OAuthClient; onChanged: () => void }) {
  const [secret, setSecret] = useState<string | null>(null);

  const facts = [
    ['CLIENT ID', application.clientId],
    ['KIND', KINDS[kindOf(application)].label],
    ['OUR OWN', application.firstParty ? 'Yes, no permission screen' : 'No'],
    ['GRANTS', application.grantTypes.join(', ')],
    ['AUDIENCES', application.audiences.join(', ') || 'None'],
    ['REGISTERED', formatDateTime(application.createdAt)],
  ];

  return (
    <>
      {secret && <NewSecret secret={secret} />}
      <div className="grid grid-cols-[1.6fr_1fr] gap-[14px] items-start">
        <EditForm application={application} onSaved={onChanged} />
        <div className="flex flex-col gap-[14px]">
          <section className="glass p-[22px]">
            <div className="flex items-center justify-between mb-[16px]">
              <h2 className="m-0 text-[16px] font-semibold">Details</h2>
              <StatusPill tone={application.enabled ? 'ok' : 'warn'}>{application.enabled ? 'Enabled' : 'Disabled'}</StatusPill>
            </div>
            <dl className="flex flex-col gap-[14px] m-0">
              {facts.map(([label, value]) => (
                <div key={label}>
                  <dt className="cap">{label}</dt>
                  <dd className="m-0 font-mono text-fg-bright text-[13px] mt-1 break-all">{value}</dd>
                </div>
              ))}
            </dl>
          </section>
          <Actions application={application} onChanged={onChanged} onNewSecret={setSecret} />
        </div>
      </div>
    </>
  );
}

function EditForm({ application, onSaved }: { application: OAuthClient; onSaved: () => void }) {
  const [outcome, setOutcome] = useState<{ saved: true } | { error: string } | null>(null);
  const { control, handleSubmit, formState: { isSubmitting } } = useForm<ApplicationValues>({
    resolver: zodResolver(applicationSchema),
    defaultValues: {
      name: application.name,
      clientId: application.clientId,
      kind: kindOf(application),
      redirectUris: application.redirectUris.join('\n'),
      postLogoutRedirectUris: application.postLogoutRedirectUris.join('\n'),
      allowedScopes: application.allowedScopes,
      firstParty: application.firstParty,
    },
  });

  const onSubmit = async (values: ApplicationValues) => {
    setOutcome(null);
    try {
      await adminApi.updateApplication(application.clientId, {
        name: values.name,
        allowedScopes: values.allowedScopes,
        ...(signsUsersIn(application) && {
          redirectUris: lines(values.redirectUris),
          postLogoutRedirectUris: lines(values.postLogoutRedirectUris),
        }),
      });
      setOutcome({ saved: true });
      onSaved();
    } catch (error) {
      setOutcome({ error: failureMessage(error) });
    }
  };

  return (
    <form noValidate onSubmit={handleSubmit(onSubmit)} aria-label="Edit application" className="glass p-6 flex flex-col gap-5">
      {outcome && 'error' in outcome && <FormAlert>{outcome.error}</FormAlert>}
      <ApplicationFields control={control} />
      <div className="flex items-center gap-4">
        <Button type="submit" disabled={isSubmitting}>{isSubmitting ? 'Saving…' : 'Save changes'}</Button>
        <span role="status" className="text-fg-2 text-[13px]">{outcome && 'saved' in outcome && 'Saved.'}</span>
      </div>
    </form>
  );
}

function Actions({ application, onChanged, onNewSecret }: {
  application: OAuthClient;
  onChanged: () => void;
  onNewSecret: (secret: string) => void;
}) {
  const navigate = useNavigate();
  const [open, setOpen] = useState<'enabled' | 'secret' | 'delete' | null>(null);
  const { clientId, enabled, name, type } = application;

  const dialogs = {
    enabled: {
      title: enabled ? `Disable ${name}?` : `Enable ${name}?`,
      subtitle: enabled ? 'Nobody will be able to sign in through it until you enable it again.' : 'It will be able to use Authlyn again.',
      action: enabled ? 'Disable' : 'Enable',
      danger: enabled,
      run: async () => {
        await adminApi.updateApplication(clientId, { enabled: !enabled });
        onChanged();
      },
    },
    secret: {
      title: 'Make a new secret?',
      subtitle: `The current secret stops working at once. ${name} can't use Authlyn until it has the new one.`,
      action: 'Make new secret',
      danger: true,
      run: async () => onNewSecret((await adminApi.rotateApplicationSecret(clientId)).clientSecret),
    },
    delete: {
      title: `Delete ${name}?`,
      subtitle: "This can't be undone. To stop it for a while, disable it instead.",
      action: 'Delete application',
      danger: true,
      run: async () => {
        await adminApi.deleteApplication(clientId);
        await navigate('/admin/apps');
      },
    },
  };

  return (
    <>
      <section className="glass p-[22px]">
        <h2 className="m-0 mb-[14px] text-[16px] font-semibold">Actions</h2>
        <div className="flex flex-wrap gap-[10px]">
          <Button variant="ghost" size="sm" onClick={() => setOpen('enabled')}>{enabled ? 'Disable…' : 'Enable…'}</Button>
          {type === 'confidential' && (
            <Button variant="ghost" size="sm" onClick={() => setOpen('secret')}>New secret…</Button>
          )}
          <Button variant="danger" size="sm" onClick={() => setOpen('delete')}>Delete…</Button>
        </div>
      </section>
      {open && <ConfirmModal {...dialogs[open]} onClose={() => setOpen(null)} />}
    </>
  );
}

function ConfirmModal({ title, subtitle, action, danger, run, onClose }: {
  title: string;
  subtitle: string;
  action: string;
  danger: boolean;
  run: () => Promise<void>;
  onClose: () => void;
}) {
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState('');

  const confirm = async () => {
    setBusy(true);
    setError('');
    try {
      await run();
      onClose();
    } catch (failure) {
      setError(failureMessage(failure));
      setBusy(false);
    }
  };

  return (
    <Modal
      title={title}
      subtitle={subtitle}
      onClose={onClose}
      actions={
        <>
          <Button variant="ghost" size="sm" onClick={onClose}>Cancel</Button>
          <Button variant={danger ? 'danger' : 'primary'} size="sm" disabled={busy} onClick={confirm}>{action}</Button>
        </>
      }
    >
      {error && <p role="alert" className="text-danger-soft text-[13px] m-0">{error}</p>}
    </Modal>
  );
}
