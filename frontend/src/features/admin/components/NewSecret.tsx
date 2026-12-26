import { CopyButton } from '@/components/ui/CopyButton';

/** A client secret, right after it was made. Authlyn keeps only a hash, so this is the one chance to copy it. */
export function NewSecret({ secret }: { secret: string }) {
  return (
    <section aria-label="Client secret" className="glass p-[22px] mb-[18px]">
      <div className="flex items-center gap-3">
        <h2 className="m-0 mr-auto text-[16px] font-semibold">Copy the secret now</h2>
        <CopyButton text={secret}>Copy secret</CopyButton>
      </div>
      <p className="mt-[6px] mb-[14px] text-fg-2 text-[13px]">
        It won't be shown again. Keep it on the application's server, never in a browser or mobile app.
      </p>
      <code className="codeblock block break-all whitespace-pre-wrap">{secret}</code>
    </section>
  );
}
