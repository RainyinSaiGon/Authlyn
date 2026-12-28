import { useCallback, useState } from 'react';
import { AdminShell } from '@/components/layout/AdminShell';
import { Button } from '@/components/ui/Button';
import { EmptyState } from '@/components/ui/EmptyState';
import { SelectList } from '@/components/ui/SelectList';
import { StatusPill } from '@/components/ui/StatusPill';
import { adminApi } from '@/features/admin/api/adminApi';
import { AdminList } from '@/features/admin/components/AdminList';
import { ConfirmModal } from '@/features/admin/components/ConfirmModal';
import { LoadError } from '@/features/admin/components/LoadError';
import { WebhookDeliveries } from '@/features/admin/components/WebhookDeliveries';
import { WebhookForm } from '@/features/admin/components/WebhookForm';
import { EVENT_GROUPS } from '@/features/admin/webhooks';
import { authErrorMessage } from '@/features/auth/errors';
import { useResource } from '@/shared/hooks/useResource';
import type { Webhook } from '@/shared/types/admin';

const failureMessage = (error: unknown) => authErrorMessage(error, {
  403: 'Your account no longer has admin access.',
  404: 'This webhook was deleted.',
  409: 'This webhook is paused.',
});

const groupLabel = (value: string) => EVENT_GROUPS.find((g) => g.value === value)?.label ?? value;

export function Webhooks() {
  const { data: webhooks, error, loading, reload } = useResource(adminApi.webhooks);
  const [selectedId, setSelectedId] = useState<string | null>(null);
  const [creating, setCreating] = useState(false);
  const selected = webhooks?.find((w) => w.id === selectedId) ?? webhooks?.[0];

  return (
    <AdminShell
      active="webhooks"
      crumbs={['Admin console', 'Webhooks']}
      title="Webhooks"
      actions={<Button size="sm" icon="plus" onClick={() => setCreating(true)}>New webhook</Button>}
    >
      <p className="mt-0 mb-[18px] text-fg-3 text-[13px]">
        Tells your other systems when something happens in Authlyn. Each event is signed with the keys on the JWKS page.
      </p>
      {error !== undefined && <LoadError error={error} what="the webhooks" onRetry={reload} />}
      <div aria-busy={loading}>
        {!webhooks && loading && <p className="text-fg-3 text-[13px]">Loading…</p>}
        {webhooks?.length === 0 && <EmptyState title="No webhooks yet" body="Add the address of a system that should hear about events." />}
        {webhooks && selected && (
          <div className="grid xl:grid-cols-[1fr_1.8fr] gap-[14px] items-start">
            <div className="glass overflow-hidden">
              <SelectList
                label="Webhooks"
                items={webhooks}
                selectedIndex={webhooks.indexOf(selected)}
                onSelect={(index) => setSelectedId(webhooks[index]?.id ?? null)}
                getKey={(w) => w.id}
                itemClassName="px-[18px] py-[14px]"
                renderItem={(w) => (
                  <>
                    <span className="block font-mono text-[12px] text-fg-bright break-all mb-[8px]">{w.url}</span>
                    <WebhookStatus webhook={w} />
                  </>
                )}
              />
            </div>
            <WebhookDetail key={selected.id} webhook={selected} onChanged={reload} />
          </div>
        )}
      </div>
      {creating && (
        <WebhookForm
          onClose={() => setCreating(false)}
          onSaved={(saved) => {
            setCreating(false);
            setSelectedId(saved.id);
            reload();
          }}
        />
      )}
    </AdminShell>
  );
}

function WebhookStatus({ webhook }: { webhook: Webhook }) {
  if (!webhook.enabled) return <StatusPill tone="warn">Paused</StatusPill>;
  if (webhook.lastStatus === 'failed') return <StatusPill tone="err">Last delivery failed</StatusPill>;
  return <StatusPill>On</StatusPill>;
}

function WebhookDetail({ webhook, onChanged }: { webhook: Webhook; onChanged: () => void }) {
  const { id, url, events, enabled } = webhook;
  const [page, setPage] = useState(0);
  const load = useCallback((signal: AbortSignal) => adminApi.webhookDeliveries(id, page, signal), [id, page]);
  const deliveries = useResource(load);
  const [editing, setEditing] = useState(false);
  const [asking, setAsking] = useState<'pause' | 'delete' | null>(null);
  const [notice, setNotice] = useState<{ text: string; failed: boolean } | null>(null);

  const setEnabled = async (next: boolean) => {
    await adminApi.updateWebhook(id, { url, events, enabled: next });
    onChanged();
  };

  /** For actions that need no question first. */
  const run = async (action: () => Promise<void>, done: string) => {
    setNotice(null);
    try {
      await action();
      setNotice({ text: done, failed: false });
    } catch (error) {
      setNotice({ text: failureMessage(error), failed: true });
    }
  };

  const dialogs = {
    pause: {
      title: 'Pause this webhook?',
      subtitle: 'It hears nothing about what happens while it is paused.',
      action: 'Pause webhook',
      danger: false,
      run: () => setEnabled(false),
    },
    delete: {
      title: 'Delete this webhook?',
      subtitle: "Its deliveries are deleted too. This can't be undone.",
      action: 'Delete webhook',
      danger: true,
      run: async () => {
        await adminApi.deleteWebhook(id);
        onChanged();
      },
    },
  };

  return (
    <div className="flex flex-col gap-[14px] min-w-0">
      <section aria-label="Webhook" className="glass p-[22px]">
        <h2 className="m-0 font-mono font-medium text-[14px] break-all">{url}</h2>
        <p className="mt-[8px] mb-[16px] text-fg-2 text-[13px]">Hears about: {events.map(groupLabel).join(', ')}</p>
        <div className="flex flex-wrap items-center gap-[10px]">
          {enabled ? (
            <>
              <Button
                size="sm"
                onClick={() => run(async () => {
                  await adminApi.testWebhook(id);
                  deliveries.reload();
                }, 'Test event queued. It goes out within a few seconds.')}
              >
                Send a test
              </Button>
              <Button variant="ghost" size="sm" onClick={() => setAsking('pause')}>Pause…</Button>
            </>
          ) : (
            <Button size="sm" onClick={() => run(() => setEnabled(true), 'The webhook is on again.')}>Turn on</Button>
          )}
          <Button variant="ghost" size="sm" onClick={() => setEditing(true)}>Edit…</Button>
          <Button variant="danger" size="sm" onClick={() => setAsking('delete')}>Delete…</Button>
        </div>
        <p role={notice?.failed ? 'alert' : 'status'} className={`mb-0 mt-[12px] text-[13px] empty:hidden ${notice?.failed ? 'text-danger-soft' : 'text-fg-2'}`}>
          {notice?.text}
        </p>
      </section>

      <div className="flex items-center justify-between">
        <h2 className="m-0 text-[15px] font-semibold">Deliveries</h2>
        <Button variant="ghost" size="sm" icon="refresh" onClick={deliveries.reload}>Refresh</Button>
      </div>
      <div>
        <AdminList
          what="deliveries"
          resource={deliveries}
          page={page}
          onPage={setPage}
          empty={{ title: 'Nothing sent yet', body: 'Deliveries of the last 30 days appear here.' }}
        >
          {(items) => <WebhookDeliveries webhookId={id} deliveries={items} onResent={deliveries.reload} />}
        </AdminList>
      </div>

      {editing && (
        <WebhookForm
          webhook={webhook}
          onClose={() => setEditing(false)}
          onSaved={() => {
            setEditing(false);
            onChanged();
          }}
        />
      )}
      {asking && <ConfirmModal {...dialogs[asking]} failureMessage={failureMessage} onClose={() => setAsking(null)} />}
    </div>
  );
}
