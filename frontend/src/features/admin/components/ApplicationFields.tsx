import { useController, useWatch, type Control } from 'react-hook-form';
import { FormTextArea } from '@/components/form/FormTextArea';
import { FormTextField } from '@/components/form/FormTextField';
import { scopesFor, type ApplicationValues } from '@/features/admin/applications';

/** The fields that can also be changed after an application is registered. */
export function ApplicationFields({ control }: { control: Control<ApplicationValues> }) {
  const [kind, firstParty] = useWatch({ control, name: ['kind', 'firstParty'] });
  const { field: scopes } = useController({ control, name: 'allowedScopes' });

  const offered = scopesFor(kind, firstParty);

  const toggleScope = (scope: string, checked: boolean) =>
    scopes.onChange(checked ? [...scopes.value, scope] : scopes.value.filter((s) => s !== scope));

  return (
    <>
      <FormTextField control={control} name="name" label="Name" hint="Users see this name when they sign in." />
      {kind !== 'service' && (
        <>
          <FormTextArea
            control={control}
            name="redirectUris"
            label="Redirect URIs"
            hint="Where users go after they sign in. One per line. Only these exact addresses are allowed."
          />
          <FormTextArea
            control={control}
            name="postLogoutRedirectUris"
            label="Sign-out redirect URIs"
            hint="Where users can go after they sign out. One per line. Optional."
          />
        </>
      )}
      {offered.length > 0 && (
        <fieldset className="m-0 p-0 border-0 flex flex-col gap-[10px]">
          <legend className="p-0 mb-[10px] text-[13px] font-medium">What it may ask for</legend>
          {offered.map(({ value, label }) => (
            <label key={value} className="flex items-center gap-[10px] text-[13.5px]">
              <input
                type="checkbox"
                className="accent-accent"
                checked={scopes.value.includes(value)}
                onChange={(event) => toggleScope(value, event.target.checked)}
              />
              <span>{label} <span className="font-mono text-fg-3 text-[12px]">{value}</span></span>
            </label>
          ))}
        </fieldset>
      )}
    </>
  );
}
