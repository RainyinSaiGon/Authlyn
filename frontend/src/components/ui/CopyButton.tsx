import { useState } from 'react';
import { Button } from './Button';

interface CopyButtonProps {
  text: string;
  children: string;
  failureMessage?: string;
}

/** Copies `text`, and says whether it worked. `children` names what is copied, e.g. "Copy URL". */
export function CopyButton({ text, children, failureMessage }: CopyButtonProps) {
  const [result, setResult] = useState('');

  const copy = async () => {
    try {
      await navigator.clipboard.writeText(text);
      setResult('Copied');
    } catch {
      setResult(failureMessage ?? "Couldn't copy. Select the text instead.");
    }
  };

  return (
    <>
      <span role="status" className="text-fg-3 text-[12.5px]">{result}</span>
      <Button variant="ghost" size="sm" icon="copy" onClick={copy}>{children}</Button>
    </>
  );
}
