import { useState } from 'react';
import { zodResolver } from '@hookform/resolvers/zod';
import { useForm } from 'react-hook-form';
import { Link } from 'react-router-dom';
import { AccountShell } from '@/components/layout/AccountShell';
import { FormTextField } from '@/components/form/FormTextField';
import { Avatar } from '@/components/ui/Avatar';
import { Button } from '@/components/ui/Button';
import { Icon } from '@/components/ui/Icon';
import type { IconName } from '@/components/ui/Icon';
import { StatusPill } from '@/components/ui/StatusPill';
import { SignOutButton } from '@/features/account/components/SignOutButton';
import { profileSchema, type ProfileValues } from '@/features/account/schemas';
import { accountApi } from '@/features/auth/api/accountApi';
import { FormAlert } from '@/features/auth/components/FormAlert';
import { authErrorMessage } from '@/features/auth/errors';
import { useCurrentUser } from '@/features/auth/hooks/useCurrentUser';
import { userLabel } from '@/shared/format';
import type { CurrentUser } from '@/shared/types/auth';

const SINCE_FORMAT = new Intl.DateTimeFormat('en-AU', { day: 'numeric', month: 'short', year: 'numeric' });

export function Profile() {
  const current = useCurrentUser();
  const [saved, setSaved] = useState<CurrentUser | null>(null);
  const loaded = current.status === 'ready' ? current.user : null;
  // What the last save returned is newer than what the page loaded.
  const user = saved && saved.userId === loaded?.userId ? saved : loaded;

  return (
    <AccountShell active="profile">
      <div className="flex justify-between items-end mb-6">
        <div aria-busy={current.status === 'loading'}>
          <p className="eye">PROFILE</p>
          <h1 className="text-[32px] font-medium tracking-[-0.01em] m-0 mt-2">
            {user ? userLabel(user) : current.status === 'loading' ? 'Loading your profile…' : 'Your profile'}
          </h1>
          {current.status === 'error' && (
            <p role="alert" className="text-danger-soft text-[12.5px] mt-1 mb-0">
              We couldn't load your profile. Refresh the page to try again.
            </p>
          )}
          {user && (
            <div className="text-fg-3 text-[12.5px] font-mono mt-1">
              {user.email}
              {!user.emailVerified && ' (unverified)'} — since {SINCE_FORMAT.format(new Date(user.createdAt))}
            </div>
          )}
          {user && !user.emailVerified && user.email && (
            <Link to="/auth/verify-email" className="text-accent text-[12.5px]">Confirm your email</Link>
          )}
        </div>
        <SignOutButton />
      </div>

      {user && (
        <>
          <ProfileForm key={user.userId} user={user} onSaved={setSaved} />
          <SignInMethods user={user} />
        </>
      )}
    </AccountShell>
  );
}

function ProfileForm({ user, onSaved }: { user: CurrentUser; onSaved: (user: CurrentUser) => void }) {
  const [formError, setFormError] = useState<string | null>(null);
  const { control, handleSubmit, reset, formState: { isSubmitting, isDirty } } = useForm<ProfileValues>({
    resolver: zodResolver(profileSchema),
    defaultValues: { displayName: user.displayName ?? '' },
  });
  const [justSaved, setJustSaved] = useState(false);

  const onSubmit = async (values: ProfileValues) => {
    setFormError(null);
    setJustSaved(false);
    try {
      const updated = await accountApi.updateProfile(values);
      reset({ displayName: updated.displayName ?? '' });
      setJustSaved(true);
      onSaved(updated);
    } catch (error) {
      setFormError(authErrorMessage(error));
    }
  };

  return (
    <form
      noValidate
      onSubmit={handleSubmit(onSubmit)}
      aria-label="Edit your profile"
      className="glass p-6 grid sm:grid-cols-[120px_1fr] gap-7"
    >
      <Avatar name={userLabel(user)} size="xl" />
      <div className="flex flex-col gap-5 max-w-[420px]">
        {formError && <FormAlert>{formError}</FormAlert>}
        <FormTextField control={control} name="displayName" label="Display name" autoComplete="name" />
        <div className="flex items-center gap-4">
          <Button type="submit" disabled={isSubmitting || !isDirty}>{isSubmitting ? 'Saving…' : 'Save'}</Button>
          <span role="status" className="text-fg-2 text-[13px]">{justSaved && !isDirty && 'Saved'}</span>
        </div>
      </div>
    </form>
  );
}

function SignInMethods({ user }: { user: CurrentUser }) {
  const social = (provider: string, name: string, icon: IconName) => {
    const linked = user.identities.find((identity) => identity.provider === provider);
    return { name, icon, on: linked !== undefined, detail: linked?.email };
  };
  const methods = [
    { name: 'Password', icon: 'lock' as IconName, on: user.hasPassword, detail: null },
    social('google', 'Google', 'google'),
    social('github', 'GitHub', 'github'),
  ];

  return (
    <>
      <h2 className="text-[18px] font-semibold mt-8 mb-[14px]">Ways to sign in</h2>
      <ul aria-label="Ways to sign in" className="glass p-[6px] m-0 list-none">
        {methods.map((method) => (
          <li key={method.name} className="flex items-center justify-between px-[18px] py-[14px] border-b border-border last:border-b-0">
            <div className="flex items-center gap-[14px]">
              <div className="w-[34px] h-[34px] rounded-[10px] bg-white/[0.04] border border-border flex items-center justify-center shrink-0">
                <Icon name={method.icon} size={16} />
              </div>
              <div>
                <div className="text-[14px] font-medium">{method.name}</div>
                {method.detail && <div className="text-[12px] text-fg-3 font-mono">{method.detail}</div>}
              </div>
            </div>
            {method.on
              ? <StatusPill tone="ok">On</StatusPill>
              : <span className="text-fg-3 text-[12.5px]">Not set up</span>}
          </li>
        ))}
      </ul>
    </>
  );
}
