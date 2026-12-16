import { useEffect, useState } from 'react';
import { Alert } from '../../components/ui/Alert';
import { formatMoneyMinor, isApiError } from '../../lib/errors';
import { biddingApi } from './biddingApi';
import type { PublicBid } from './biddingTypes';

export interface BidHistoryProps {
  listingId: string;
  /** Changes whenever a new bid is accepted so the history refetches. */
  refreshKey?: number;
}

function formatPlacedAt(value: string): string {
  return new Intl.DateTimeFormat('en', { dateStyle: 'medium', timeStyle: 'short' }).format(new Date(value));
}

/**
 * Public bid history with masked bidder names (FR-702, AC-081).
 */
export function BidHistory({ listingId, refreshKey = 0 }: BidHistoryProps) {
  const [bids, setBids] = useState<PublicBid[] | null>(null);
  const [error, setError] = useState<unknown>(null);

  useEffect(() => {
    let cancelled = false;
    setError(null);
    biddingApi
      .bids(listingId)
      .then((page) => {
        if (!cancelled) {
          setBids(page.content);
        }
      })
      .catch((reason: unknown) => {
        if (!cancelled) {
          setBids(null);
          setError(reason);
        }
      });
    return () => {
      cancelled = true;
    };
  }, [listingId, refreshKey]);

  return (
    <section aria-labelledby="bid-history-heading" className="space-y-3">
      <h2 id="bid-history-heading" className="text-2xl">
        Bid history
      </h2>
      {error ? (
        <Alert variant="danger" title="Bid history unavailable">
          {isApiError(error) ? error.message : 'The bid history could not be loaded.'}
        </Alert>
      ) : null}
      {!error && bids === null ? <p className="text-sm text-text-muted">Loading bid history…</p> : null}
      {!error && bids !== null && bids.length === 0 ? (
        <p className="text-sm text-text-muted">No bids yet.</p>
      ) : null}
      {!error && bids !== null && bids.length > 0 ? (
        <ol className="divide-y divide-border rounded-md border border-border bg-surface">
          {bids.map((bid) => (
            <li key={`${bid.placedAt}-${bid.amount.amountMinor}`} className="flex flex-wrap items-center justify-between gap-2 p-3">
              <span className="font-semibold tabular-nums">{formatMoneyMinor(bid.amount.amountMinor)}</span>
              <span className="text-sm text-text-muted">
                {bid.bidderDisplayName} · {formatPlacedAt(bid.placedAt)}
              </span>
            </li>
          ))}
        </ol>
      ) : null}
    </section>
  );
}
