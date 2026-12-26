import { useCallback, useState } from 'react';
import { zodResolver } from '@hookform/resolvers/zod';
import { QRCodeSVG } from 'qrcode.react';
import { useForm } from 'react-hook-form';
import { FormTextField } from '@/components/form/FormTextField';
import { Button } from '@/components/ui/Button';
import { CopyButton } from '@/components/ui/CopyButton';
import { accountApi } from '@/features/auth/api/accountApi';
import { FormAlert } from '@/features/auth/components/FormAlert';
import { authErrorMessage, hasStatus } from '@/features/auth/errors';
import { mfaCodeSchema, mfaPasswordSchema, type MfaCodeValues, type MfaPasswordValues } from '@/features/auth/schemas';
import { formatDateTime } from '@/shared/format';
import { useResource } from '@/shared/hooks/useResource';
import type { MfaStatus, TotpEnrollment } from '@/shared/types/auth';

type Step =
  | { name: 'idle' }
  | { name: 'password' }
  | { name: 'scan'; enrollment: TotpEnrollment }
  | { name: 'codes'; codes: string[] }
  | { name: 'new-codes' }
  | { name: 'turn-off' };

const IDLE: Step = { name: 'idle' };

export function TwoStepSection({ hasPassword, onChanged }: { hasPassword: boolean; onChanged: () => void }) {
  const load = useCallback((signal: AbortSignal) => accountApi.mfaStatus(signal), []);
  const { data: status, error, reload } = useResource(load);
  const [step, setStep] = useState<Step>(IDLE);
  const [startError, setStartError] = useState<string | null>(null);

  const changed = () => {
    reload();
    onChanged();
  };
  const cancel = () => setStep(IDLE);
  const showCodes = (codes: string[]) => {
    setStep({ name: 'codes', codes });
    changed();
  };
  const start = async () => {
    setStartError(null);
    if (hasPassword) {
      setStep({ name: 'password' });
      return;
    }
    try {
      setStep({ name: 'scan', enrollment: await accountApi.enrollTotp() });
    } catch (cause) {
      setStartError(authErrorMessage(cause));
    }
  };

  if (error !== undefined && !status) {
    return (
      <div role="alert" className="glass p-[22px] flex items-center gap-4 text-[13.5px]">
        <span>We couldn't load two-step sign-in.</span>
        <Button variant="ghost" size="sm" icon="refresh" onClick={reload}>Try again</Button>
      </div>
    );
  }
  if (!status) return <p className="text-fg-3 text-[13px]">Loading…</p>;

  return (
    <div className="glass p-6 flex flex-col gap-5 max-w-[520px]">
      {step.name === 'idle' && (
        <Overview
          status={status}
          onStart={start}
          onNewCodes={() => setStep({ name: 'new-codes' })}
          onTurnOff={() => setStep({ name: 'turn-off' })}
        />
      )}
      {step.name === 'idle' && startError && <FormAlert>{startError}</FormAlert>}
      {step.name === 'password' && (
        <PasswordForm onDone={(enrollment) => setStep({ name: 'scan', enrollment })} onCancel={cancel} />
      )}
      {step.name === 'scan' && (
        <>
          <Scan enrollment={step.enrollment} />
          <CodeForm
            label="Code from your app"
            action="Turn on"
            submit={async (code) => showCodes((await accountApi.confirmTotp(code)).recoveryCodes)}
            onCancel={cancel}
          />
        </>
      )}
      {step.name === 'codes' && <RecoveryCodes codes={step.codes} onDone={cancel} />}
      {step.name === 'new-codes' && (
        <>
          <p className="m-0 text-fg-2 text-[13.5px]">Your current recovery codes will stop working.</p>
          <CodeForm
            label="Code from your app, or a recovery code"
            action="Get new codes"
            submit={async (code) => showCodes((await accountApi.replaceRecoveryCodes(code)).recoveryCodes)}
            onCancel={cancel}
          />
        </>
      )}
      {step.name === 'turn-off' && (
        <>
          <p className="m-0 text-fg-2 text-[13.5px]">Signing in will need only your first step again.</p>
          <CodeForm
            label="Code from your app, or a recovery code"
            action="Turn off"
            submit={async (code) => {
              await accountApi.disableTotp(code);
              setStep(IDLE);
              changed();
            }}
            onCancel={cancel}
          />
        </>
      )}
    </div>
  );
}

function Overview({ status, onStart, onNewCodes, onTurnOff }: {
  status: MfaStatus;
  onStart: () => void;
  onNewCodes: () => void;
  onTurnOff: () => void;
}) {
  if (status.enabled) {
    return (
      <>
        <p className="m-0 text-fg-2 text-[13.5px]">
          <strong className="text-mint font-medium">On</strong>
          {status.enabledAt && ` since ${formatDateTime(status.enabledAt)}`}. Signing in asks for a code from your
          authenticator app. Recovery codes left: {status.recoveryCodesLeft}.
        </p>
        <div className="flex items-center gap-3">
          <Button variant="ghost" size="sm" onClick={onNewCodes}>New recovery codes</Button>
          <Button variant="danger" size="sm" onClick={onTurnOff}>Turn off</Button>
        </div>
      </>
    );
  }
  if (!status.available) {
    return <p className="m-0 text-fg-2 text-[13.5px]">Two-step sign-in is not set up on this server yet.</p>;
  }
  return (
    <>
      <p className="m-0 text-fg-2 text-[13.5px]">
        Off. Turn it on to also need a code from an app on your phone, so a stolen password is not enough to sign in.
      </p>
      <div><Button onClick={onStart}>Set up</Button></div>
    </>
  );
}

function PasswordForm({ onDone, onCancel }: { onDone: (enrollment: TotpEnrollment) => void; onCancel: () => void }) {
  const [formError, setFormError] = useState<string | null>(null);
  const { control, handleSubmit, setError, formState: { isSubmitting } } = useForm<MfaPasswordValues>({
    resolver: zodResolver(mfaPasswordSchema),
    defaultValues: { password: '' },
  });
  const onSubmit = async ({ password }: MfaPasswordValues) => {
    setFormError(null);
    try {
      onDone(await accountApi.enrollTotp(password));
    } catch (error) {
      if (hasStatus(error, 403)) setError('password', { message: 'That is not your password' }, { shouldFocus: true });
      else setFormError(authErrorMessage(error));
    }
  };
  return (
    <form noValidate onSubmit={handleSubmit(onSubmit)} aria-label="Confirm your password" className="flex flex-col gap-5">
      {formError && <FormAlert>{formError}</FormAlert>}
      <FormTextField control={control} name="password" label="Your password" type="password" autoComplete="current-password" />
      <Actions action="Continue" working={isSubmitting} onCancel={onCancel} />
    </form>
  );
}

function CodeForm({ label, action, submit, onCancel }: {
  label: string;
  action: string;
  submit: (code: string) => Promise<void>;
  onCancel: () => void;
}) {
  const [formError, setFormError] = useState<string | null>(null);
  const { control, handleSubmit, setError, formState: { isSubmitting } } = useForm<MfaCodeValues>({
    resolver: zodResolver(mfaCodeSchema),
    defaultValues: { code: '' },
  });
  const onSubmit = async ({ code }: MfaCodeValues) => {
    setFormError(null);
    try {
      await submit(code);
    } catch (error) {
      if (hasStatus(error, 403)) {
        setError('code', { message: 'That code is wrong or was used already. Try the next one' }, { shouldFocus: true });
      } else {
        setFormError(authErrorMessage(error));
      }
    }
  };
  return (
    <form noValidate onSubmit={handleSubmit(onSubmit)} aria-label={action} className="flex flex-col gap-5">
      {formError && <FormAlert>{formError}</FormAlert>}
      <FormTextField control={control} name="code" label={label} autoComplete="one-time-code" mono />
      <Actions action={action} working={isSubmitting} onCancel={onCancel} />
    </form>
  );
}

function Actions({ action, working, onCancel }: { action: string; working: boolean; onCancel: () => void }) {
  return (
    <div className="flex items-center gap-3">
      <Button type="submit" disabled={working}>{working ? 'Checking…' : action}</Button>
      <Button variant="ghost" onClick={onCancel}>Cancel</Button>
    </div>
  );
}

function Scan({ enrollment }: { enrollment: TotpEnrollment }) {
  return (
    <>
      <p className="m-0 text-fg-2 text-[13.5px]">
        Scan this with an authenticator app, such as Google Authenticator or 1Password. Then type the code it shows.
      </p>
      <div className="self-start rounded-[10px] bg-white p-3">
        <QRCodeSVG value={enrollment.otpauthUri} size={176} title="QR code for your authenticator app" />
      </div>
      <div className="text-[12.5px] text-fg-3">
        Can't scan it? Type this key into the app:
        <div className="mt-2 flex items-center gap-3">
          <code className="font-mono text-fg-2 break-all">{enrollment.secret}</code>
          <CopyButton text={enrollment.secret}>Copy key</CopyButton>
        </div>
      </div>
    </>
  );
}

function RecoveryCodes({ codes, onDone }: { codes: string[]; onDone: () => void }) {
  return (
    <>
      <p role="status" className="m-0 text-fg-2 text-[13.5px]">
        Save these recovery codes somewhere safe. If you lose your phone, each one signs you in once. You won't see them
        again.
      </p>
      <ul aria-label="Recovery codes" className="m-0 p-0 list-none grid sm:grid-cols-2 gap-2 font-mono text-[13.5px]">
        {codes.map((code) => <li key={code}>{code}</li>)}
      </ul>
      <div className="flex items-center gap-3">
        <Button onClick={onDone}>I saved them</Button>
        <CopyButton text={codes.join('\n')}>Copy codes</CopyButton>
      </div>
    </>
  );
}
