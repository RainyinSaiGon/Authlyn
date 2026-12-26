import { useState } from 'react';
import { AdminShell } from '@/components/layout/AdminShell';
import { Button } from '@/components/ui/Button';
import { fetchJwks, jwksUrl } from '@/features/admin/api/jwksApi';
import { LoadError } from '@/features/admin/components/LoadError';
import { useAdminResource } from '@/features/admin/hooks/useAdminResource';

/** Key size in bits: the modulus is base64url, so every 4 characters hold 3 bytes. */
const keyBits = (modulus: string) => Math.floor((modulus.length * 3) / 4) * 8;

export function JWKS() {
  const { data, error, loading, reload } = useAdminResource(fetchJwks);
  const [copyResult, setCopyResult] = useState('');
  const url = jwksUrl();

  const copyUrl = async () => {
    try {
      await navigator.clipboard.writeText(url);
      setCopyResult('Copied');
    } catch {
      setCopyResult("Couldn't copy. Select the address instead.");
    }
  };

  return (
    <AdminShell active="jwks" crumbs={['Admin console', 'JWKS']} title="JWKS">
      <p className="mt-0 mb-[18px] text-fg-3 text-[13px]">
        The public keys other services use to check that a token was signed by Authlyn.
      </p>
      {error !== undefined && <LoadError error={error} what="the signing keys" onRetry={reload} />}
      <div aria-busy={loading}>
        {!data && loading && <p className="text-fg-3 text-[13px]">Loading…</p>}
        {data && (
          <>
            <div className="grid grid-cols-2 gap-[14px] mb-[22px]">
              {data.keys.map((k) => (
                <section key={k.kid} className="glass p-[20px]">
                  <h2 className="m-0 font-mono text-[13px] font-medium break-all">{k.kid}</h2>
                  <div className="text-fg-3 text-[12px] mt-[4px] font-mono">
                    {k.alg} · {k.use} · {k.kty} {keyBits(k.n)}-bit
                  </div>
                </section>
              ))}
            </div>
            <section className="glass p-[22px]">
              <div className="flex items-center gap-3 mb-[14px]">
                <h2 className="m-0 mr-auto text-[14px] font-mono font-medium break-all">{url}</h2>
                <span role="status" className="text-fg-3 text-[12.5px]">{copyResult}</span>
                <Button variant="ghost" size="sm" onClick={copyUrl}>Copy URL</Button>
              </div>
              <pre className="codeblock text-[11.5px] whitespace-pre-wrap break-all leading-[1.65]">{JSON.stringify(data, null, 2)}</pre>
            </section>
          </>
        )}
      </div>
    </AdminShell>
  );
}
