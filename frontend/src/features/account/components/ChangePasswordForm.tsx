import { useState } from 'react';
import { zodResolver } from '@hookform/resolvers/zod';
import { useForm, useWatch } from 'react-hook-form';
import { Link } from 'react-router-dom';
import { FormTextField } from '@/components/form/FormTextField';
import { Button } from '@/components/ui/Button';
import { accountApi } from '@/features/auth/api/accountApi';
import { FormAlert } from '@/features/auth/components/FormAlert';
import { PasswordRules } from '@/features/auth/components/PasswordRules';
import { authErrorMessage, hasStatus } from '@/features/auth/errors';
import { changePasswordSchema, type ChangePasswordValues } from '@/features/auth/schemas';

export function ChangePasswordForm({ onChanged }: { onChanged: () => void }) {
  const [outcome, setOutcome] = useState<{ done: true } | { error: string } | null>(null);
  const { control, handleSubmit, reset, setError, formState: { isSubmitting } } = useForm<ChangePasswordValues>({
    resolver: zodResolver(changePasswordSchema),
    defaultValues: { currentPassword: '', newPassword: '', confirmPassword: '' },
  });
  const newPassword = useWatch({ control, name: 'newPassword' });

  const onSubmit = async ({ currentPassword, newPassword }: ChangePasswordValues) => {
    setOutcome(null);
    try {
      await accountApi.changePassword({ currentPassword, newPassword });
      reset();
      setOutcome({ done: true });
      onChanged();
    } catch (error) {
      if (hasStatus(error, 403)) {
        setError('currentPassword', { message: 'That is not your current password' }, { shouldFocus: true });
        return;
      }
      setOutcome({ error: authErrorMessage(error, { 400: 'That password was not accepted. Check the requirements.' }) });
    }
  };

  return (
    <form
      noValidate
      onSubmit={handleSubmit(onSubmit)}
      aria-label="Change your password"
      className="glass p-6 flex flex-col gap-5 max-w-[520px]"
    >
      {outcome && 'error' in outcome && <FormAlert>{outcome.error}</FormAlert>}
      <FormTextField
        control={control}
        name="currentPassword"
        label="Current password"
        type="password"
        autoComplete="current-password"
      />
      <FormTextField control={control} name="newPassword" label="New password" type="password" autoComplete="new-password" />
      <PasswordRules password={newPassword} />
      <FormTextField
        control={control}
        name="confirmPassword"
        label="Confirm new password"
        type="password"
        autoComplete="new-password"
      />
      <div className="flex items-center gap-4">
        <Button type="submit" disabled={isSubmitting}>{isSubmitting ? 'Changing…' : 'Change password'}</Button>
        <Link to="/auth/forgot-password" className="text-accent text-[12.5px]">Forgot it?</Link>
      </div>
      <p role="status" className="m-0 text-fg-2 text-[13px]">
        {outcome && 'done' in outcome
          ? 'Password changed. Your other sessions were signed out.'
          : 'Changing it signs you out everywhere else.'}
      </p>
    </form>
  );
}
