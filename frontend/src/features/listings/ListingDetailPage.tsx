import { useEffect, useRef, useState } from 'react';
import { useLocation, useNavigate, useParams } from 'react-router-dom';
import { Alert } from '../../components/ui/Alert';
import { AppLink } from '../../components/ui/AppLink';
import { Button } from '../../components/ui/Button';
import { BannerSlot } from '../../components/layout/BannerSlot';
import { NotFoundPage } from '../../components/pages/NotFoundPage';
import { Skeleton } from '../../components/ui/Skeleton';
import { useAuth } from '../../lib/auth';
import { cn } from '../../lib/cn';
import { formatMoneyMinor, isApiError } from '../../lib/errors';
import { catalogApi } from '../catalog/catalogApi';
import type { CatalogDetail } from '../catalog/catalogTypes';
import { ImageGallery } from '../catalog/ImageGallery';
import { CommentList } from '../comments/CommentList';
import { inquiriesApi } from '../inquiries/inquiryApi';
import { BidHistory } from '../bidding/BidHistory';
import { BidPanel } from '../bidding/BidPanel';
import { ordersApi } from '../orders/ordersApi';

const CONDITION_LABELS: Record<string, string> = {
  NEW: 'New',
  LIKE_NEW: 'Like new',
  GOOD: 'Good',
  FAIR: 'Fair',
  FOR_PARTS: 'For parts',
};

function formatDate(value: string | null): string | null {
  if (!value) {
    return null;
  }
  return new Intl.DateTimeFormat('en', { dateStyle: 'medium' }).format(new Date(value));
}

function SellerPanel({ detail }: { detail: CatalogDetail }) {
  const contact = detail.seller.contact;
  const location = useLocation();
  const navigate = useNavigate();
  const { isAuthenticated, user } = useAuth();
  const [asking, setAsking] = useState(false);
  const [askError, setAskError] = useState<unknown>(null);
  const returnTo = `${location.pathname}${location.search}`;
  const canAsk = isAuthenticated && user?.id !== detail.seller.id;

  async function ask() {
    if (!canAsk) {
      return;
    }
    setAsking(true);
    setAskError(null);
    try {
      const thread = await inquiriesApi.open(detail.id);
      navigate(`/inquiries/${thread.id}`);
    } catch (reason: unknown) {
      setAskError(reason);
    } finally {
      setAsking(false);
    }
  }

  return (
    <section aria-labelledby="seller-heading" className="rounded-md border border-border bg-surface p-4">
      <h2 id="seller-heading" className="text-xl">
        Seller
      </h2>
      <p className="mt-2 font-medium">{detail.seller.displayName}</p>
      {detail.seller.city ? <p className="text-sm text-text-muted">{detail.seller.city}</p> : null}
      {contact ? (
        <dl className="mt-3 space-y-1 text-sm">
          {contact.email ? (
            <div className="flex flex-wrap gap-1">
              <dt className="font-medium">Email:</dt>
              <dd>
                <a href={`mailto:${contact.email}`} className="focus-ring rounded-sm">
                  {contact.email}
                </a>
              </dd>
            </div>
          ) : null}
          {contact.phone ? (
            <div className="flex flex-wrap gap-1">
              <dt className="font-medium">Phone:</dt>
              <dd>
                <a href={`tel:${contact.phone}`} className="focus-ring rounded-sm">
                  {contact.phone}
                </a>
              </dd>
            </div>
          ) : null}
        </dl>
      ) : (
        <p className="mt-3 text-sm text-text-muted">This seller has not shared contact details.</p>
      )}

      {canAsk ? (
        <div className="mt-3 space-y-2">
          <Button onClick={() => void ask()} busy={asking}>
            Ask the seller
          </Button>
          {askError ? (
            <Alert variant="danger" title="Could not start the conversation">
              {isApiError(askError) ? askError.message : 'Try again.'}
            </Alert>
          ) : null}
        </div>
      ) : null}

      {!isAuthenticated ? (
        <p className="mt-3 text-sm">
          <AppLink
            to={`/login?returnTo=${encodeURIComponent(returnTo)}`}
            className="focus-ring rounded-sm font-medium"
          >
            Sign in to ask the seller
          </AppLink>
        </p>
      ) : null}
    </section>
  );
}

export function ListingDetailPage() {
  const { id } = useParams<{ id: string }>();
  const location = useLocation();
  const { isAuthenticated, user } = useAuth();
  const navigate = useNavigate();
  const [detail, setDetail] = useState<CatalogDetail | null>(null);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState<unknown>(null);
  const [reload, setReload] = useState(0);
  const [buying, setBuying] = useState(false);
  const [buyError, setBuyError] = useState<unknown>(null);
  const [historyVersion, setHistoryVersion] = useState(0);
  const hasDetailRef = useRef(false);

  useEffect(() => {
    if (!id) {
      setLoading(false);
      return;
    }
    let cancelled = false;
    // A refresh keeps the loaded panel mounted so bid errors and the entered amount survive.
    if (!hasDetailRef.current) {
      setLoading(true);
    }
    setError(null);
    catalogApi
      .detail(id)
      .then((result) => {
        if (!cancelled) {
          hasDetailRef.current = true;
          setDetail(result);
          document.title = `${result.title} — Marketplace`;
        }
      })
      .catch((reason: unknown) => {
        if (!cancelled) {
          hasDetailRef.current = false;
          setDetail(null);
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
  }, [id, reload]);

  if (!id || (isApiError(error) && (error.status === 404 || error.code === 'MARKETPLACE_NOT_FOUND'))) {
    return <NotFoundPage />;
  }

  if (loading) {
    return (
      <section className="space-y-4">
        <h1>Listing</h1>
        <p className="text-sm text-text-muted">Listing {id}</p>
        <Skeleton className="h-10 w-2/3" label="Loading listing" />
        <Skeleton className="h-80 w-full" />
      </section>
    );
  }

  if (error || !detail) {
    return (
      <section className="space-y-4">
        <h1>Listing</h1>
        <p className="text-sm text-text-muted">Listing {id}</p>
        <Alert
          variant="danger"
          title="Listing unavailable"
          action={
            <Button variant="secondary" onClick={() => setReload((value) => value + 1)}>
              Try again
            </Button>
          }
        >
          {isApiError(error) ? error.message : 'This listing could not be loaded.'}
        </Alert>
      </section>
    );
  }

  const returnTo = `${location.pathname}${location.search}`;
  const statusLabel = detail.status === 'SOLD' ? 'Sold' : detail.status === 'EXPIRED' ? 'Expired' : null;

  async function buyNow() {
    if (!detail) {
      return;
    }
    setBuying(true);
    setBuyError(null);
    try {
      const order = await ordersApi.create(detail.id);
      navigate(`/orders/${order.id}`);
    } catch (reason: unknown) {
      setBuyError(reason);
    } finally {
      setBuying(false);
    }
  }

  const auctionDetail = detail.saleMode === 'AUCTION';

  return (
    <section className={cn('space-y-6', auctionDetail && 'pb-72 desktop:pb-0')}>
      <div className="flex flex-wrap items-center gap-2 text-sm">
        <AppLink to="/catalog" className="focus-ring rounded-sm">
          Back to catalog
        </AppLink>
        {statusLabel ? (
          <span className="rounded-full border border-border px-3 py-1 font-semibold">{statusLabel}</span>
        ) : null}
      </div>

      <div className="grid gap-6 desktop:grid-cols-[minmax(0,1.3fr)_minmax(18rem,0.7fr)] wide:grid-cols-[minmax(0,1.3fr)_minmax(18rem,0.7fr)_300px]">
        <ImageGallery title={detail.title} images={detail.images} />

        <div className="space-y-4">
          <p className="text-sm text-text-muted">{detail.category.name}</p>
          <h1>{detail.title}</h1>
          {detail.rating ? (
            <p
              className="text-sm text-text-muted"
              aria-label={`Rated ${detail.rating.average.toFixed(1)} out of 5 from ${detail.rating.count} ${
                detail.rating.count === 1 ? 'rating' : 'ratings'
              }`}
            >
              <span aria-hidden="true">★</span> {detail.rating.average.toFixed(1)} out of 5 (
              {detail.rating.count} {detail.rating.count === 1 ? 'rating' : 'ratings'})
            </p>
          ) : (
            <p className="text-sm text-text-muted">No ratings yet</p>
          )}
          {detail.saleMode === 'AUCTION' && detail.auction ? (
            <BidPanel
              detail={detail}
              onRefresh={() => setReload((value) => value + 1)}
              onBidRecorded={() => setHistoryVersion((value) => value + 1)}
            />
          ) : (
            <div className="rounded-md border border-border bg-surface p-4">
              <p className="text-3xl font-semibold">
                {detail.price ? formatMoneyMinor(detail.price.amountMinor) : '—'}
              </p>
            </div>
          )}
          <dl className="grid grid-cols-2 gap-3 text-sm">
            <div>
              <dt className="font-medium">Condition</dt>
              <dd className="text-text-muted">{CONDITION_LABELS[detail.condition] ?? detail.condition}</dd>
            </div>
            <div>
              <dt className="font-medium">Posted</dt>
              <dd className="text-text-muted">{formatDate(detail.postedAt) ?? '—'}</dd>
            </div>
          </dl>

          {detail.saleMode === 'FIXED_PRICE' && detail.canBuyNow && isAuthenticated
          && user?.id !== detail.seller.id ? (
            <div className="space-y-2">
              <Button onClick={() => void buyNow()} busy={buying}>
                Buy now
              </Button>
              {buyError ? (
                <Alert variant="danger" title="Could not start the order">
                  {isApiError(buyError) ? buyError.message : 'Try again.'}
                </Alert>
              ) : null}
            </div>
          ) : null}

          {!isAuthenticated ? (
            <Alert variant="info" title="Sign in to bid or buy">
              <AppLink
                to={`/login?returnTo=${encodeURIComponent(returnTo)}`}
                className="focus-ring rounded-sm font-medium text-text underline"
              >
                Sign in
              </AppLink>{' '}
              to bid, buy or contact the seller.
            </Alert>
          ) : null}

          <SellerPanel detail={detail} />

          {isAuthenticated && user?.id !== detail.seller.id ? (
            <p className="text-sm">
              <AppLink
                to={`/listings/${detail.id}/report`}
                className="font-medium text-primary underline underline-offset-2"
              >
                Report this listing
              </AppLink>
            </p>
          ) : null}
        </div>

        <aside
          aria-label="Listing banner"
          className="desktop:col-span-2 wide:col-span-1 wide:col-start-3 wide:row-start-1"
        >
          <div className="wide:sticky wide:top-24">
            <BannerSlot slot="LISTING_DETAIL" />
          </div>
        </aside>
      </div>

      <section aria-labelledby="description-heading" className="max-w-prose space-y-2">
        <h2 id="description-heading" className="text-2xl">
          Description
        </h2>
        <p className="whitespace-pre-wrap text-text">{detail.description}</p>
      </section>

      <CommentList listingId={detail.id} />

      {detail.saleMode === 'AUCTION' ? (
        <BidHistory listingId={detail.id} refreshKey={historyVersion} />
      ) : null}
    </section>
  );
}
