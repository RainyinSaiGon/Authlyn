import { useState } from 'react';
import { Button } from '@/components/ui/Button';
import { Modal } from '@/components/ui/Modal';

/** Asks before doing something, and stays open with the reason when it fails. */
export function ConfirmModal({ title, subtitle, action, danger, run, failureMessage, onClose }: {
  title: string;
  subtitle: string;
  action: string;
  danger: boolean;
  run: () => Promise<void>;
  failureMessage: (error: unknown) => string;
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
