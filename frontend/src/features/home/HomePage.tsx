import { useEffect, useState } from 'react';
import { useLocation } from 'react-router-dom';
import { Alert } from '../../components/ui/Alert';
import { AppLink } from '../../components/ui/AppLink';
import { Button } from '../../components/ui/Button';
import { EmptyState } from '../../components/ui/EmptyState';
import { Skeleton } from '../../components/ui/Skeleton';
import { BannerSlot } from '../../components/layout/BannerSlot';
import { isApiError } from '../../lib/errors';
import { useAuth } from '../../lib/auth';
import { catalogApi } from '../catalog/catalogApi';
import type { CatalogCard } from '../catalog/catalogTypes';
import { ListingCard } from '../catalog/ListingCard';

const PAGE_SIZE = 100;

async function fetchAllListings(): Promise<CatalogCard[]> {
  const first = await catalogApi.search({ size: String(PAGE_SIZE) });
  if (first.totalPages <= 1) {
    return first.content;
  }
  const remaining = await Promise.all(
    Array.from({ length: first.totalPages - 1 }, (_, index) =>
      catalogApi.search({ size: String(PAGE_SIZE), page: String(index + 1) }),
    ),
  );
  return first.content.concat(...remaining.map((page) => page.content));
}

export function HomePage() {
  const location = useLocation();
  const { isAuthenticated, hasRole } = useAuth();
  const [listings, setListings] = useState<CatalogCard[]>([]);
  const [listingsLoading, setListingsLoading] = useState(true);
  const [listingsError, setListingsError] = useState<unknown>(null);
  const [listingsReload, setListingsReload] = useState(0);

  useEffect(() => {
    let cancelled = false;
    setListingsLoading(true);
    setListingsError(null);
    fetchAllListings()
      .then((result) => {
        if (!cancelled) {
          setListings(result);
        }
      })
      .catch((reason: unknown) => {
        if (!cancelled) {
          setListings([]);
          setListingsError(reason);
        }
      })
      .finally(() => {
        if (!cancelled) {
          setListingsLoading(false);
        }
      });
    return () => {
      cancelled = true;
    };
  }, [listingsReload]);

  if (
    import.meta.env.VITE_AUTH_STUB === 'true' &&
    new URLSearchParams(location.search).get('crash') === '1'
  ) {
    throw new Error('Forced render error for the browser error-boundary scenario');
  }

  const canSell = hasRole('SELLER');
  const primaryClass =
    'inline-flex min-h-control items-center rounded-sm bg-primary px-4 text-sm font-medium text-on-primary no-underline hover:bg-primary-hover';
  const secondaryClass =
    'inline-flex min-h-control items-center rounded-sm border border-border-control px-4 text-sm font-medium text-text no-underline hover:bg-surface-muted';

  return (
    <div className="flex flex-col gap-8">
      <section aria-labelledby="home-hero-heading" className="flex flex-col gap-4">
        <h1 id="home-hero-heading" className="text-4xl tablet:text-4xl">
          Marketplace
        </h1>
        <p className="max-w-prose text-lg text-text">
          Buy and sell second-hand items at a fixed price or at auction. Payments are simulated in
          this demonstration.
        </p>
        <div className="flex flex-wrap gap-3">
          <AppLink to="/catalog" className={primaryClass}>
            Browse the catalog
          </AppLink>
          {isAuthenticated ? (
            canSell ? (
              <AppLink to="/sell/new" className={secondaryClass}>
                Sell an item
              </AppLink>
            ) : (
              <AppLink to="/account" className={secondaryClass}>
                Your account
              </AppLink>
            )
          ) : (
            <AppLink to="/register" className={secondaryClass}>
              Create an account
            </AppLink>
          )}
        </div>
      </section>

      <BannerSlot slot="HOME_HERO" />

      <section aria-labelledby="all-listings-heading" className="flex flex-col gap-4">
        <div className="flex flex-wrap items-end justify-between gap-3">
          <div>
            <h2 id="all-listings-heading" className="text-2xl">
              All listings
            </h2>
            {!listingsLoading && !listingsError ? (
              <p className="text-sm text-text-muted" aria-live="polite">
                {listings.length} {listings.length === 1 ? 'listing' : 'listings'}
              </p>
            ) : null}
          </div>
          <AppLink to="/catalog" className={secondaryClass}>
            Browse with filters
          </AppLink>
        </div>

        {listingsError ? (
          <Alert
            variant="danger"
            title="Listings unavailable"
            action={
              <Button variant="secondary" onClick={() => setListingsReload((value) => value + 1)}>
                Try again
              </Button>
            }
          >
            {isApiError(listingsError) ? listingsError.message : 'The listings could not be loaded.'}
          </Alert>
        ) : listingsLoading ? (
          <div className="grid gap-4 tablet:grid-cols-2 desktop:grid-cols-3" aria-label="Loading listings">
            {Array.from({ length: 6 }, (_, index) => (
              <Skeleton key={index} className="h-80 w-full" />
            ))}
          </div>
        ) : listings.length === 0 ? (
          <EmptyState
            title="No listings yet"
            description="Listings appear here as soon as sellers publish them."
            action={
              isAuthenticated ? (
                canSell ? (
                  <AppLink to="/sell/new" className={primaryClass}>
                    Create a listing
                  </AppLink>
                ) : (
                  <AppLink to="/catalog" className={primaryClass}>
                    Browse the catalog
                  </AppLink>
                )
              ) : (
                <AppLink to="/register" className={primaryClass}>
                  Be the first to sell
                </AppLink>
              )
            }
          />
        ) : (
          <ul className="grid gap-4 tablet:grid-cols-2 desktop:grid-cols-3">
            {listings.map((card) => (
              <li key={card.id}>
                <ListingCard card={card} />
              </li>
            ))}
          </ul>
        )}
      </section>
    </div>
  );
}
