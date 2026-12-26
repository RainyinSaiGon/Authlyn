import { Button } from '@/components/ui/Button';
import { hasStatus } from '@/features/auth/errors';

/** Shown in place of admin data that could not be loaded. */
export function LoadError({ error, what, onRetry }: { error: unknown; what: string; onRetry: () => void }) {
  return (
    <div role="alert" className="glass p-[22px] flex items-center gap-4 text-[13.5px] mb-[18px]">
      <span>
        {hasStatus(error, 403)
          ? 'Your account no longer has admin access.'
          : `We couldn't load ${what}.`}
      </span>
      <Button variant="ghost" size="sm" icon="refresh" onClick={onRetry}>Try again</Button>
    </div>
  );
}
