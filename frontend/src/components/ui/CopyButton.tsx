import { useState } from 'react';
import { Button } from './Button';

/** Copies `text`, and says whether it worked. `children` names what is copied, e.g. "Copy URL". */
export function CopyButton({ text, children }: { text: string; children: string }) {
  const [result, setResult] = useState('');

  const copy = async () => {
    try {
      await navigator.clipboard.writeText(text);
      setResult('Copied');
    } catch {
      setResult("Couldn't copy. Select the text instead.");
    }
  };

  return (
    <>
      <span role="status" className="text-fg-3 text-[12.5px]">{result}</span>
      <Button variant="ghost" size="sm" icon="copy" onClick={copy}>{children}</Button>
    </>
  );
}
