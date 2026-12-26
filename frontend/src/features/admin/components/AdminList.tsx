import type { ReactNode } from 'react';
import { EmptyState } from '@/components/ui/EmptyState';
import type { AdminResource } from '@/features/admin/hooks/useAdminResource';
import type { AdminPage } from '@/shared/types/admin';
import { LoadError } from './LoadError';
import { Pagination } from './Pagination';

interface AdminListProps<T> {
  /** Lower-case plural of what is listed, e.g. "users". */
  what: string;
  resource: AdminResource<AdminPage<T>>;
  page: number;
  onPage: (page: number) => void;
  empty: { title: string; body?: string; action?: ReactNode };
  children: (items: T[]) => ReactNode;
}

/** One page of admin data, with its loading, error and empty states and its pagination. */
export function AdminList<T>({ what, resource, page, onPage, empty, children }: AdminListProps<T>) {
  const { data, error, loading, reload } = resource;
  return (
    <>
      {error !== undefined && <LoadError error={error} what={`the ${what}`} onRetry={reload} />}
      <div aria-busy={loading}>
        {!data && loading && <p className="text-fg-3 text-[13px]">Loading…</p>}
        {data?.items.length === 0 && <EmptyState {...empty} />}
        {data && data.items.length > 0 && children(data.items)}
        {data && (
          <Pagination
            label={`${what.charAt(0).toUpperCase()}${what.slice(1)} pages`}
            page={page}
            totalPages={data.totalPages}
            onPage={onPage}
          />
        )}
      </div>
    </>
  );
}
