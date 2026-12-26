import { StatusPill } from '@/components/ui/StatusPill';

/** Shown on screens that are still mockups, so nobody mistakes their contents for real data. */
export function SampleDataNotice() {
  return (
    <p className="mt-0 mb-[18px] flex items-center gap-[10px] text-[13px] text-fg-2">
      <StatusPill tone="warn">Sample data</StatusPill>
      This page isn't connected yet. Nothing on it is real.
    </p>
  );
}
