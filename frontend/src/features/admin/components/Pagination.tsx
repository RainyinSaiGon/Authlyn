import { Button } from '@/components/ui/Button';

interface PaginationProps {
  /** Names the navigation for screen readers, e.g. "Users pages". */
  label: string;
  /** From 0, as in the API. */
  page: number;
  totalPages: number;
  onPage: (page: number) => void;
}

export function Pagination({ label, page, totalPages, onPage }: PaginationProps) {
  if (totalPages <= 1 && page === 0) return null;
  return (
    <nav aria-label={label} className="flex items-center justify-end gap-[10px] mt-[14px]">
      <Button variant="ghost" size="sm" icon="chevL" disabled={page === 0} onClick={() => onPage(page - 1)}>
        Previous
      </Button>
      <span className="text-fg-3 text-[12.5px] font-mono">page {page + 1} / {Math.max(totalPages, 1)}</span>
      <Button variant="ghost" size="sm" iconRight="chevR" disabled={page + 1 >= totalPages} onClick={() => onPage(page + 1)}>
        Next
      </Button>
    </nav>
  );
}
