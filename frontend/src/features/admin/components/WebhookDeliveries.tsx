import { useState } from 'react';
import { Button } from '@/components/ui/Button';
import { StatusPill } from '@/components/ui/StatusPill';
import { adminApi } from '@/features/admin/api/adminApi';
import { describeAnswer } from '@/features/admin/webhooks';
import { authErrorMessage } from '@/features/auth/errors';
import { formatCount, formatDateTime } from '@/shared/format';
import type { WebhookDelivery } from '@/shared/types/admin';

const STATUS = {
  delivered: { tone: 'ok', label: 'Delivered' },
  pending: { tone: 'warn', label: 'Waiting' },
  failed: { tone: 'err', label: 'Failed' },
} as const;

export function WebhookDeliveries({ webhookId, deliveries, onResent }: {
  webhookId: string;
  deliveries: WebhookDelivery[];
  onResent: () => void;
}) {
  return (
    <ul aria-label="Deliveries" className="m-0 p-0 list-none glass">
      {deliveries.map((d) => <Delivery key={d.id} webhookId={webhookId} delivery={d} onResent={onResent} />)}
    </ul>
  );
}

function Delivery({ webhookId, delivery: d, onResent }: { webhookId: string; delivery: WebhookDelivery; onResent: () => void }) {
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState('');
  const { tone, label } = STATUS[d.status];

  const resend = async () => {
    setBusy(true);
    setError('');
    try {
      await adminApi.resendWebhookDelivery(webhookId, d.id);
      onResent();
    } catch (failure) {
      setError(authErrorMessage(failure, { 409: 'It is already on its way.' }));
    } finally {
      setBusy(false);
    }
  };

  return (
    <li className="px-[18px] py-[14px] border-b border-b-border last:border-b-0">
      <div className="flex items-center gap-3">
        <div className="mr-auto min-w-0">
          <div className="font-mono text-[12.5px] text-accent-soft break-all">{d.eventType}</div>
          <div className="text-fg-3 text-[12px] mt-[3px]">
            {formatDateTime(d.createdAt)} · {describeAnswer(d)}
            {d.attempts > 1 && ` · ${formatCount(d.attempts, 'attempt')}`}
            {d.attempts > 0 && d.nextAttemptAt && ` · next attempt ${formatDateTime(d.nextAttemptAt)}`}
          </div>
        </div>
        <StatusPill tone={tone}>{label}</StatusPill>
        {d.status !== 'pending' && (
          <Button variant="ghost" size="sm" disabled={busy} aria-label={`Send again: ${d.eventType}`} onClick={resend}>Send again</Button>
        )}
      </div>
      {error && <p role="alert" className="text-danger-soft text-[12.5px] mb-0">{error}</p>}
      <details className="mt-[8px] text-[12px]">
        <summary className="text-fg-3 cursor-pointer">Contents</summary>
        <pre className="codeblock text-[11.5px] whitespace-pre-wrap break-all mt-[8px]">
          {JSON.stringify({ id: d.id, type: d.eventType, ...d.payload }, null, 2)}
        </pre>
      </details>
    </li>
  );
}
