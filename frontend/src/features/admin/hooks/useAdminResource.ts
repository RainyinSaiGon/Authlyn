import { useCallback, useEffect, useState } from 'react';

type Loader<T> = (signal: AbortSignal) => Promise<T>;
type Settled<T> = { load: Loader<T>; attempt: number; data?: T; error?: unknown };

export type AdminResource<T> = {
  /** The latest data. While a new page or filter loads, this is still the previous result. */
  data: T | undefined;
  error: unknown;
  loading: boolean;
  reload: () => void;
};

/**
 * Loads admin data and reloads when `load` changes, so wrap it in `useCallback` with the
 * filters it uses. Answers to superseded requests are dropped.
 */
export function useAdminResource<T>(load: Loader<T>): AdminResource<T> {
  const [attempt, setAttempt] = useState(0);
  const [settled, setSettled] = useState<Settled<T> | null>(null);

  useEffect(() => {
    const controller = new AbortController();
    load(controller.signal).then(
      (data) => {
        if (!controller.signal.aborted) setSettled({ load, attempt, data });
      },
      (error: unknown) => {
        if (!controller.signal.aborted) setSettled({ load, attempt, error });
      },
    );
    return () => controller.abort();
  }, [load, attempt]);

  const reload = useCallback(() => setAttempt((n) => n + 1), []);
  const loading = settled?.load !== load || settled.attempt !== attempt;
  return { data: settled?.data, error: loading ? undefined : settled.error, loading, reload };
}
