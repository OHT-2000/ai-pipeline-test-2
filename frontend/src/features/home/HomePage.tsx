import { useEffect, useState, type FormEvent } from 'react';
import { useLocation, useSearchParams } from 'react-router-dom';
import { Alert } from '../../components/ui/Alert';
import { AppLink } from '../../components/ui/AppLink';
import { Button } from '../../components/ui/Button';
import { EmptyState } from '../../components/ui/EmptyState';
import { Input } from '../../components/ui/Input';
import { Skeleton } from '../../components/ui/Skeleton';
import { BannerSlot } from '../../components/layout/BannerSlot';
import { isApiError } from '../../lib/errors';
import { useAuth } from '../../lib/auth';
import { catalogApi } from '../catalog/catalogApi';
import type { CatalogCard } from '../catalog/catalogTypes';
import { ListingCard } from '../catalog/ListingCard';

const PAGE_SIZE = 100;

async function fetchAllListings(query: string): Promise<CatalogCard[]> {
  const search = { query: query || undefined, size: String(PAGE_SIZE) };
  const first = await catalogApi.search(search);
  if (first.totalPages <= 1) {
    return first.content;
  }
  const remaining = await Promise.all(
    Array.from({ length: first.totalPages - 1 }, (_, index) =>
      catalogApi.search({ ...search, page: String(index + 1) }),
    ),
  );
  return first.content.concat(...remaining.map((page) => page.content));
}

export function HomePage() {
  const location = useLocation();
  const { isAuthenticated, hasRole } = useAuth();
  const [searchParams, setSearchParams] = useSearchParams();
  const query = searchParams.get('query') ?? '';
  const [searchDraft, setSearchDraft] = useState(query);
  const [listings, setListings] = useState<CatalogCard[]>([]);
  const [listingsLoading, setListingsLoading] = useState(true);
  const [listingsError, setListingsError] = useState<unknown>(null);
  const [listingsReload, setListingsReload] = useState(0);

  useEffect(() => {
    setSearchDraft(query);
  }, [query]);

  useEffect(() => {
    const timer = window.setTimeout(() => {
      if (searchDraft === query) {
        return;
      }
      const next = new URLSearchParams(searchParams);
      if (searchDraft.trim()) {
        next.set('query', searchDraft.trim());
      } else {
        next.delete('query');
      }
      setSearchParams(next, { replace: true });
    }, 300);
    return () => window.clearTimeout(timer);
  }, [searchDraft, query, searchParams, setSearchParams]);

  useEffect(() => {
    let cancelled = false;
    setListingsLoading(true);
    setListingsError(null);
    fetchAllListings(query)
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
  }, [query, listingsReload]);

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

  function applyQuery(value: string) {
    const next = new URLSearchParams(searchParams);
    if (value.trim()) {
      next.set('query', value.trim());
    } else {
      next.delete('query');
    }
    setSearchParams(next, { replace: true });
  }

  function submitSearch(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    applyQuery(searchDraft);
  }

  function clearSearch() {
    setSearchDraft('');
    applyQuery('');
  }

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

      <div className="grid gap-6 tablet:grid-cols-[16rem_minmax(0,1fr)]">
        <aside aria-label="Search listings" className="space-y-3 tablet:sticky tablet:top-24 tablet:self-start">
          <form
            role="search"
            aria-label="Search listings"
            onSubmit={submitSearch}
            className="space-y-3 rounded-md border border-border bg-surface p-4"
          >
            <label htmlFor="home-search" className="text-sm font-medium text-text">
              Search listings
            </label>
            <Input
              id="home-search"
              type="search"
              value={searchDraft}
              placeholder="Search title or description"
              onChange={(event) => setSearchDraft(event.target.value)}
            />
            <div className="flex flex-wrap gap-2">
              <Button type="submit">Search</Button>
              {query ? (
                <Button variant="secondary" onClick={clearSearch}>
                  Clear
                </Button>
              ) : null}
            </div>
          </form>
          <p className="text-sm text-text-muted">
            <AppLink
              to={query ? `/catalog?query=${encodeURIComponent(query)}` : '/catalog'}
              className="font-medium"
            >
              Use all filters in the catalog
            </AppLink>
          </p>
        </aside>

        <section aria-labelledby="all-listings-heading" className="flex flex-col gap-4">
          <div className="flex flex-wrap items-end justify-between gap-3">
            <div>
              <h2 id="all-listings-heading" className="text-2xl">
                {query ? 'Search results' : 'All listings'}
              </h2>
              {!listingsLoading && !listingsError ? (
                <p className="text-sm text-text-muted" aria-live="polite">
                  {listings.length} {listings.length === 1 ? 'listing' : 'listings'}
                </p>
              ) : null}
            </div>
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
              title={query ? 'No listings match your search' : 'No listings yet'}
              description={
                query
                  ? 'Try a different search term or clear the search.'
                  : 'Listings appear here as soon as sellers publish them.'
              }
              action={
                query ? (
                  <Button variant="secondary" onClick={clearSearch}>
                    Clear search
                  </Button>
                ) : isAuthenticated ? (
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
    </div>
  );
}
