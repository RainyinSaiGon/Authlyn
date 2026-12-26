import { useState } from 'react';
import { zodResolver } from '@hookform/resolvers/zod';
import { useController, useForm } from 'react-hook-form';
import { Link, useNavigate } from 'react-router-dom';
import { FormTextField } from '@/components/form/FormTextField';
import { AdminShell } from '@/components/layout/AdminShell';
import { Button } from '@/components/ui/Button';
import { adminApi } from '@/features/admin/api/adminApi';
import { applicationSchema, KINDS, lines, scopesFor, type ApplicationValues, type Kind } from '@/features/admin/applications';
import { ApplicationFields } from '@/features/admin/components/ApplicationFields';
import { NewSecret } from '@/features/admin/components/NewSecret';
import { FormAlert } from '@/features/auth/components/FormAlert';
import { authErrorMessage, hasStatus } from '@/features/auth/errors';

export function NewApplication() {
  const navigate = useNavigate();
  const [failure, setFailure] = useState('');
  const [registered, setRegistered] = useState<{ clientId: string; name: string; secret: string } | null>(null);
  const { control, handleSubmit, setError, formState: { isSubmitting } } = useForm<ApplicationValues>({
    resolver: zodResolver(applicationSchema),
    defaultValues: {
      name: '', clientId: '', kind: 'browser', redirectUris: '', postLogoutRedirectUris: '',
      allowedScopes: ['openid', 'profile', 'email'], firstParty: false,
    },
  });
  const { field: kind } = useController({ control, name: 'kind' });
  const { field: firstParty } = useController({ control, name: 'firstParty' });

  const onSubmit = async (values: ApplicationValues) => {
    setFailure('');
    const { type, grantTypes } = KINDS[values.kind];
    const service = values.kind === 'service';
    const offered = scopesFor(values.kind, values.firstParty).map((s) => s.value);
    try {
      const { client, clientSecret } = await adminApi.registerApplication({
        clientId: values.clientId,
        name: values.name,
        type,
        grantTypes: [...grantTypes],
        redirectUris: service ? [] : lines(values.redirectUris),
        postLogoutRedirectUris: service ? [] : lines(values.postLogoutRedirectUris),
        allowedScopes: values.allowedScopes.filter((s) => offered.includes(s)),
        audiences: ['authlyn-api'],
        firstParty: values.firstParty,
      });
      if (clientSecret) {
        setRegistered({ clientId: client.clientId, name: client.name, secret: clientSecret });
      } else {
        await navigate(`/admin/apps/${client.clientId}`);
      }
    } catch (error) {
      if (hasStatus(error, 409)) {
        setError('clientId', { message: 'That client ID is taken' }, { shouldFocus: true });
        return;
      }
      setFailure(authErrorMessage(error, {
        400: 'These details were not accepted. Check them and try again.',
        403: 'Your account no longer has admin access.',
      }));
    }
  };

  if (registered) {
    return (
      <AdminShell active="apps" crumbs={['Admin console', 'Applications', registered.name]} title={`${registered.name} is registered`}>
        <NewSecret secret={registered.secret} />
        <Link to={`/admin/apps/${registered.clientId}`} className="btn btn-primary btn-sm">I've copied it</Link>
      </AdminShell>
    );
  }

  return (
    <AdminShell active="apps" crumbs={['Admin console', 'Applications', 'New application']} title="New application">
      <form
        noValidate
        onSubmit={handleSubmit(onSubmit)}
        aria-label="New application"
        className="glass p-6 flex flex-col gap-5 max-w-[620px]"
      >
        {failure && <FormAlert>{failure}</FormAlert>}
        <fieldset className="m-0 p-0 border-0 flex flex-col gap-[10px]">
          <legend className="p-0 mb-[10px] text-[13px] font-medium">Kind of application</legend>
          {(Object.keys(KINDS) as Kind[]).map((value) => (
            <label key={value} className="flex items-start gap-[10px] text-[13.5px]">
              <input
                type="radio"
                name={kind.name}
                className="mt-[3px] accent-accent"
                checked={kind.value === value}
                onChange={() => kind.onChange(value)}
              />
              <span>
                {KINDS[value].label}
                <span className="block text-fg-3 text-[12.5px]">{KINDS[value].hint}</span>
              </span>
            </label>
          ))}
        </fieldset>
        <FormTextField
          control={control}
          name="clientId"
          label="Client ID"
          mono
          hint="The application sends this to say who it is. It is public and can't be changed later."
        />
        <label className="flex items-start gap-[10px] text-[13.5px]">
          <input
            type="checkbox"
            className="mt-[3px] accent-accent"
            checked={firstParty.value}
            onChange={(event) => firstParty.onChange(event.target.checked)}
          />
          <span>
            This is our own application
            <span className="block text-fg-3 text-[12.5px]">
              Users won't be asked for permission. This can't be changed later.
            </span>
          </span>
        </label>
        <ApplicationFields control={control} />
        <div className="flex items-center gap-4">
          <Button type="submit" disabled={isSubmitting}>{isSubmitting ? 'Registering…' : 'Register application'}</Button>
          <Link to="/admin/apps" className="text-accent text-[13px]">Cancel</Link>
        </div>
      </form>
    </AdminShell>
  );
}
