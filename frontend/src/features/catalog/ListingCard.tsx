import { ImageOff } from 'lucide-react';
import { AppLink } from '../../components/ui/AppLink';
import { formatMoneyMinor } from '../../lib/errors';
import type { CatalogCard } from './catalogTypes';

function formatDate(value: string | null): string | null {
  if (!value) {
    return null;
  }
  return new Intl.DateTimeFormat('en', { dateStyle: 'medium', timeStyle: 'short' }).format(new Date(value));
}

function remainingLabel(seconds: number | null): string | null {
  if (seconds === null) {
    return null;
  }
  if (seconds <= 0) {
    return 'Auction ended';
  }
  const days = Math.floor(seconds / 86400);
  const hours = Math.floor((seconds % 86400) / 3600);
  if (days > 0) {
    return `${days} ${days === 1 ? 'day' : 'days'} left`;
  }
  if (hours > 0) {
    return `${hours} ${hours === 1 ? 'hour' : 'hours'} left`;
  }
  return 'Less than an hour left';
}

export function ListingCard({ card }: { card: CatalogCard }) {
  const remaining = remainingLabel(card.timeRemainingSeconds);
  return (
    <article className="flex h-full flex-col overflow-hidden rounded-md border border-border bg-surface">
      <div className="aspect-[4/3] w-full bg-surface-muted">
        {card.primaryImageUrl ? (
          <img
            src={card.primaryImageUrl}
            alt=""
            loading="lazy"
            className="h-full w-full object-cover"
          />
        ) : (
          <div className="flex h-full items-center justify-center text-text-muted">
            <ImageOff aria-hidden="true" className="h-8 w-8" />
            <span className="sr-only">No image available</span>
          </div>
        )}
      </div>
      <div className="flex flex-1 flex-col gap-2 p-4">
        <div className="flex flex-wrap items-center gap-2 text-xs">
          <span className="rounded-full border border-border px-2 py-1 font-medium">
            {card.saleMode === 'AUCTION' ? 'Auction' : 'Fixed price'}
          </span>
          <span className="text-text-muted">{card.category.name}</span>
        </div>
        <h2 className="text-lg font-semibold">
          <AppLink to={`/listings/${card.id}`} className="text-text no-underline hover:underline">
            {card.title}
          </AppLink>
        </h2>
        <p className="text-sm text-text-muted">
          {card.seller.displayName}
          {card.seller.city ? ` · ${card.seller.city}` : ''}
        </p>
        <div className="mt-auto flex items-end justify-between gap-3 pt-2">
          <div>
            {card.saleMode === 'AUCTION' ? (
              <>
                <p className="text-xs font-medium uppercase tracking-wide text-text-muted">
                  {card.currentHighBid ? 'Current bid' : 'No bids yet'}
                </p>
                <p className="text-lg font-semibold">
                  {card.currentHighBid ? formatMoneyMinor(card.currentHighBid.amountMinor) : '—'}
                </p>
              </>
            ) : (
              <p className="text-lg font-semibold">
                {card.price ? formatMoneyMinor(card.price.amountMinor) : '—'}
              </p>
            )}
            {remaining ? <p className="text-xs text-text-muted">{remaining}</p> : null}
            {card.saleMode === 'AUCTION' && card.endsAt ? (
              <p className="text-xs text-text-muted">Ends {formatDate(card.endsAt)}</p>
            ) : null}
            <p className="text-xs text-text-muted">
              {card.commentCount} {card.commentCount === 1 ? 'comment' : 'comments'}
            </p>
          </div>
          {card.rating ? (
            <p
              className="text-sm text-text-muted"
              aria-label={`Rated ${card.rating.average.toFixed(1)} out of 5 from ${card.rating.count} ${
                card.rating.count === 1 ? 'rating' : 'ratings'
              }`}
            >
              <span aria-hidden="true">★</span> {card.rating.average.toFixed(1)} out of 5 (
              {card.rating.count} {card.rating.count === 1 ? 'rating' : 'ratings'})
            </p>
          ) : (
            <p className="text-sm text-text-muted">No ratings yet</p>
          )}
        </div>
      </div>
    </article>
  );
}
