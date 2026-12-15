import { useEffect, useState } from 'react';
import { Link } from 'react-router-dom';
import { Alert } from '../../components/ui/Alert';
import { Button } from '../../components/ui/Button';
import { EmptyState } from '../../components/ui/EmptyState';
import { Skeleton } from '../../components/ui/Skeleton';
import { isApiError } from '../../lib/errors';
import { listingsApi } from './listingsApi';
import type { ListingManageView, ListingPage } from './listingTypes';

const STATUS_TABS = [
  { value: '', label: 'All' },
  { value: 'DRAFT', label: 'Draft' },
  { value: 'ACTIVE', label: 'Active' },
  { value: 'ARCHIVED', label: 'Archived' },
  { value: 'SUSPENDED', label: 'Suspended' },
] as const;

function formatDate(value: string): string {
  return new Intl.DateTimeFormat('en', { dateStyle: 'medium' }).format(new Date(value));
}

function statusLabel(status: ListingManageView['status']): string {
  return status.charAt(0) + status.slice(1).toLowerCase();
}

export function SellerListingsPage() {
  const [status, setStatus] = useState('');
  const [page, setPage] = useState(0);
  const [data, setData] = useState<ListingPage | null>(null);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState<string | null>(null);

  useEffect(() => {
    let cancelled = false;
    setLoading(true);
    setError(null);
    listingsApi
      .mine(status, page)
      .then((result) => {
        if (!cancelled) {
          setData(result);
        }
      })
      .catch((reason: unknown) => {
        if (!cancelled) {
          setError(isApiError(reason) ? reason.message : 'Your listings could not be loaded.');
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
  }, [status, page]);

  return (
    <section className="space-y-6">
      <header className="flex flex-wrap items-start justify-between gap-4">
        <div className="space-y-2">
          <h1>Seller workspace</h1>
          <p className="text-text-muted">Create, edit and publish your listings.</p>
        </div>
        <Link
          to="/sell/new"
          className="focus-ring inline-flex min-h-control items-center justify-center rounded-sm bg-primary px-4 py-2 text-sm font-medium text-on-primary hover:bg-primary-hover"
        >
          Create a listing
        </Link>
      </header>

      <nav aria-label="Listing status" className="flex flex-wrap gap-2">
        {STATUS_TABS.map((tab) => (
          <Button
            key={tab.value || 'all'}
            variant={status === tab.value ? 'primary' : 'secondary'}
            aria-current={status === tab.value ? 'page' : undefined}
            onClick={() => {
              setStatus(tab.value);
              setPage(0);
            }}
          >
            {tab.label}
          </Button>
        ))}
      </nav>

      {error ? (
        <Alert variant="danger" title="Listings unavailable">
          {error}
        </Alert>
      ) : null}

      {loading ? (
        <div className="space-y-2" aria-label="Loading listings">
          <Skeleton className="h-24 w-full" />
          <Skeleton className="h-24 w-full" />
        </div>
      ) : data && data.content.length === 0 ? (
        <EmptyState
          title="No listings here yet"
          description={status ? 'Try another status or create a new listing.' : 'Create your first listing to get started.'}
          action={
            <Link
              to="/sell/new"
              className="focus-ring inline-flex min-h-control items-center justify-center rounded-sm bg-primary px-4 py-2 text-sm font-medium text-on-primary hover:bg-primary-hover"
            >
              Create a listing
            </Link>
          }
        />
      ) : data ? (
        <>
          <ul className="grid gap-3">
            {data.content.map((listing) => (
              <li key={listing.id} className="rounded-md border border-border bg-surface p-4">
                <div className="flex flex-wrap items-start justify-between gap-3">
                  <div className="min-w-0">
                    <h2 className="break-words text-lg font-semibold">{listing.title}</h2>
                    <p className="mt-1 text-sm text-text-muted">
                      {listing.category.name} · {listing.saleMode === 'AUCTION' ? 'Auction' : 'Fixed price'} · Updated {formatDate(listing.updatedAt)}
                    </p>
                    {listing.status === 'SUSPENDED' && listing.suspendedReasonCode ? (
                      <p className="mt-1 text-sm text-danger">Suspended: {listing.suspendedReasonCode}</p>
                    ) : null}
                  </div>
                  <span className="rounded-full border border-border px-3 py-1 text-xs font-semibold">
                    {statusLabel(listing.status)}
                  </span>
                </div>
                <div className="mt-4 flex flex-wrap items-center gap-3">
                  <Link
                    to={`/sell/${listing.id}/edit`}
                    className="focus-ring inline-flex min-h-control items-center justify-center rounded-sm border border-border-control bg-surface px-4 py-2 text-sm font-medium hover:bg-surface-muted"
                  >
                    {listing.status === 'DRAFT' ? 'Edit draft' : 'View or edit'}
                  </Link>
                  <span className="text-sm text-text-muted">
                    {listing.images.length} {listing.images.length === 1 ? 'image' : 'images'}
                  </span>
                </div>
              </li>
            ))}
          </ul>

          <nav aria-label="Listing pagination" className="flex flex-wrap items-center justify-between gap-3">
            <Button variant="secondary" disabled={page === 0} onClick={() => setPage((value) => value - 1)}>
              Previous
            </Button>
            <p className="text-sm text-text-muted">
              Page {page + 1} of {Math.max(1, data.totalPages)} · {data.totalElements} listings
            </p>
            <Button
              variant="secondary"
              disabled={page + 1 >= data.totalPages}
              onClick={() => setPage((value) => value + 1)}
            >
              Next
            </Button>
          </nav>
        </>
      ) : null}
    </section>
  );
}
