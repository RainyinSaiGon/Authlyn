import { useState } from 'react';
import { zodResolver } from '@hookform/resolvers/zod';
import { useController, useForm } from 'react-hook-form';
import { FormTextField } from '@/components/form/FormTextField';
import { Button } from '@/components/ui/Button';
import { Modal } from '@/components/ui/Modal';
import { adminApi } from '@/features/admin/api/adminApi';
import { EVENT_GROUPS, webhookSchema, type WebhookValues } from '@/features/admin/webhooks';
import { FormAlert } from '@/features/auth/components/FormAlert';
import { authErrorMessage } from '@/features/auth/errors';
import type { Webhook } from '@/shared/types/admin';

/** Makes a webhook, or changes the given one. */
export function WebhookForm({ webhook, onClose, onSaved }: {
  webhook?: Webhook;
  onClose: () => void;
  onSaved: (saved: Webhook) => void;
}) {
  const title = webhook ? 'Edit webhook' : 'New webhook';
  const [failure, setFailure] = useState<string | null>(null);
  const { control, handleSubmit, formState: { isSubmitting } } = useForm<WebhookValues>({
    resolver: zodResolver(webhookSchema),
    defaultValues: { url: webhook?.url ?? '', events: webhook?.events ?? ['user.*'] },
  });
  const { field: events, fieldState: { error: eventsError } } = useController({ control, name: 'events' });

  const onSubmit = async (values: WebhookValues) => {
    setFailure(null);
    try {
      onSaved(webhook
        ? await adminApi.updateWebhook(webhook.id, { ...values, enabled: webhook.enabled })
        : await adminApi.createWebhook({ ...values, enabled: true }));
    } catch (error) {
      setFailure(authErrorMessage(error, {
        400: 'This address was not accepted. It must start with https:// and hold no user name.',
        403: 'Your account no longer has admin access.',
        404: 'This webhook was deleted.',
        409: 'There are 20 webhooks, which is the most. Delete one first.',
      }));
    }
  };

  return (
    <Modal title={title} onClose={onClose}>
      <form noValidate onSubmit={handleSubmit(onSubmit)} aria-label={title} className="flex flex-col gap-5">
        {failure && <FormAlert>{failure}</FormAlert>}
        <FormTextField control={control} name="url" label="Address" hint="Events are sent here with POST." />
        <fieldset className="m-0 p-0 border-0 flex flex-col gap-[10px]" aria-describedby={eventsError ? 'events-error' : undefined}>
          <legend className="p-0 mb-[10px] text-[13px] font-medium">Tell it about</legend>
          {EVENT_GROUPS.map(({ value, label, hint }) => (
            <label key={value} className="flex items-baseline gap-[10px] text-[13.5px]">
              <input
                type="checkbox"
                className="accent-accent"
                checked={events.value.includes(value)}
                onChange={(event) => events.onChange(
                  event.target.checked ? [...events.value, value] : events.value.filter((e) => e !== value),
                )}
              />
              <span>{label} <span className="text-fg-3 text-[12.5px]">{hint}</span></span>
            </label>
          ))}
          {eventsError && <p id="events-error" role="alert" className="m-0 text-danger-soft text-[12.5px]">{eventsError.message}</p>}
        </fieldset>
        <div className="flex items-center gap-[10px] justify-end">
          <Button variant="ghost" size="sm" onClick={onClose}>Cancel</Button>
          <Button type="submit" size="sm" disabled={isSubmitting}>{isSubmitting ? 'Saving…' : 'Save webhook'}</Button>
        </div>
      </form>
    </Modal>
  );
}
