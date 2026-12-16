import { useEffect, useState } from 'react';
import { useSearchParams } from 'react-router-dom';
import { Alert } from '../../components/ui/Alert';
import { AppLink } from '../../components/ui/AppLink';
import { Button } from '../../components/ui/Button';
import { EmptyState } from '../../components/ui/EmptyState';
import { Skeleton } from '../../components/ui/Skeleton';
import { isApiError } from '../../lib/errors';
import { inquiriesApi } from './inquiryApi';
import type { InquiryPage, InquiryRole } from './inquiryTypes';

function formatDateTime(value: string): string {
  return new Intl.DateTimeFormat('en', { dateStyle: 'medium', timeStyle: 'short' }).format(new Date(value));
}

export function InquiriesPage() {
  const [params, setParams] = useSearchParams();
  const role: InquiryRole = params.get('role') === 'seller' ? 'seller' : 'buyer';
  const page = Math.max(0, Number.parseInt(params.get('page') ?? '0', 10) || 0);
  const [data, setData] = useState<InquiryPage | null>(null);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState<unknown>(null);
  const [reload, setReload] = useState(0);

  useEffect(() => {
    let cancelled = false;
    setLoading(true);
    setError(null);
    inquiriesApi
      .list(role, page)
      .then((result) => {
        if (!cancelled) {
          setData(result);
        }
      })
      .catch((reason: unknown) => {
        if (!cancelled) {
          setError(reason);
        }
      })
      .finally(() => {
        if (!cancelled) {
          setLoading(false);
        }
      });
    return () => {
      cancelled = true;
    };
  }, [role, page, reload]);

  function update(next: { role?: InquiryRole; page?: number }) {
    const updated = new URLSearchParams(params);
    if (next.role !== undefined) {
      updated.set('role', next.role);
    }
    if (next.page !== undefined) {
      updated.set('page', String(next.page));
    }
    setParams(updated, { replace: true });
  }

  return (
    <section className="space-y-5">
      <div>
        <h1 className="text-3xl">Inquiries</h1>
        <p className="text-sm text-text-muted">Private conversations with buyers and sellers.</p>
      </div>

      <div role="group" aria-label="Conversation role" className="flex flex-wrap gap-2">
        {(['buyer', 'seller'] as const).map((value) => (
          <button
            key={value}
            type="button"
            aria-pressed={role === value}
            className={`focus-ring min-h-control rounded-sm border px-4 py-2 text-sm font-medium ${
              role === value ? 'border-primary bg-primary text-on-primary' : 'border-border-control bg-surface'
            }`}
            onClick={() => update({ role: value, page: 0 })}
          >
            {value === 'buyer' ? 'As buyer' : 'As seller'}
          </button>
        ))}
      </div>

      {error ? (
        <Alert
          variant="danger"
          title="Inquiries unavailable"
          action={
            <Button variant="secondary" onClick={() => setReload((value) => value + 1)}>
              Try again
            </Button>
          }
        >
          {isApiError(error) ? error.message : 'Your conversations could not be loaded.'}
        </Alert>
      ) : null}

      {loading ? (
        <div className="space-y-3">
          <Skeleton className="h-28 w-full" label="Loading conversations" />
          <Skeleton className="h-28 w-full" label="Loading conversations" />
        </div>
      ) : null}

      {!loading && data && data.content.length === 0 ? (
        <EmptyState
          title="No conversations yet."
          description={
            role === 'buyer'
              ? 'Ask a seller a question from a listing to start a conversation.'
              : 'Buyer questions about your listings will appear here.'
          }
          action={<AppLink to="/catalog">Browse the catalog</AppLink>}
        />
      ) : null}

      {!loading && data && data.content.length > 0 ? (
        <ul className="space-y-3">
          {data.content.map((thread) => (
            <li key={thread.id}>
              <article className="rounded-md border border-border bg-surface p-4">
                <div className="flex flex-wrap items-start justify-between gap-3">
                  <div className="min-w-0">
                    <h2 className="text-lg font-semibold">
                      <AppLink to={`/inquiries/${thread.id}`} className="text-text no-underline hover:underline">
                        {thread.listingTitle}
                      </AppLink>
                    </h2>
                    <p className="text-sm text-text-muted">
                      {thread.viewerRole === 'buyer' ? 'Seller' : 'Buyer'}:{' '}
                      {thread.counterparty.displayName}
                      {thread.counterparty.city ? ` · ${thread.counterparty.city}` : ''}
                    </p>
                    <p className="text-sm text-text-muted">
                      Last activity {formatDateTime(thread.lastActivityAt)}
                    </p>
                  </div>
                  <span
                    className={`rounded-full border px-3 py-1 text-xs font-semibold ${
                      thread.status === 'CLOSED'
                        ? 'border-border text-text-muted'
                        : 'border-success text-success'
                    }`}
                  >
                    {thread.status === 'CLOSED' ? 'Closed' : 'Open'}
                  </span>
                </div>
                <div className="mt-3 flex flex-wrap items-center justify-between gap-2 border-t border-border pt-3 text-sm">
                  <span className="text-text-muted">
                    {thread.status === 'CLOSED' ? 'This conversation is read-only.' : 'Messages are private.'}
                  </span>
                  <AppLink to={`/inquiries/${thread.id}`} className="focus-ring rounded-sm font-medium text-primary">
                    Open conversation
                  </AppLink>
                </div>
              </article>
            </li>
          ))}
        </ul>
      ) : null}

      {data && data.totalPages > 1 ? (
        <nav aria-label="Conversation pages" className="flex items-center justify-between gap-3">
          <Button variant="secondary" disabled={page <= 0} onClick={() => update({ page: page - 1 })}>
            Previous
          </Button>
          <p className="text-sm text-text-muted">
            Page {data.page + 1} of {data.totalPages}
          </p>
          <Button
            variant="secondary"
            disabled={page + 1 >= data.totalPages}
            onClick={() => update({ page: page + 1 })}
          >
            Next
          </Button>
        </nav>
      ) : null}
    </section>
  );
}
