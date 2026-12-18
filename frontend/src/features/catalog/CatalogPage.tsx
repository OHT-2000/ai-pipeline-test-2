import { useEffect, useMemo, useState } from 'react';
import { useSearchParams } from 'react-router-dom';
import { Alert } from '../../components/ui/Alert';
import { AppLink } from '../../components/ui/AppLink';
import { Button } from '../../components/ui/Button';
import { Drawer } from '../../components/ui/Drawer';
import { EmptyState } from '../../components/ui/EmptyState';
import { Skeleton } from '../../components/ui/Skeleton';
import { BannerSlot } from '../../components/layout/BannerSlot';
import { isApiError } from '../../lib/errors';
import { listingsApi } from '../listings/listingsApi';
import type { Category } from '../listings/listingTypes';
import { catalogApi } from './catalogApi';
import type { CatalogPage as CatalogPageData, CatalogSearchParams } from './catalogTypes';
import { ListingCard } from './ListingCard';
import { SearchFilters } from './SearchFilters';

const FILTER_KEYS = [
  'query',
  'category',
  'saleMode',
  'minPriceMinor',
  'maxPriceMinor',
  'postedFrom',
  'postedTo',
  'sort',
] as const;

function valuesFrom(params: URLSearchParams): CatalogSearchParams {
  return Object.fromEntries(
    [...FILTER_KEYS, 'page', 'size']
      .map((key) => [key, params.get(key) ?? ''])
      .filter(([, value]) => value !== ''),
  ) as CatalogSearchParams;
}

function hasActiveFilters(values: CatalogSearchParams): boolean {
  return FILTER_KEYS.some((key) => {
    if (key === 'sort') {
      return Boolean(values.sort && values.sort !== 'newest');
    }
    return Boolean(values[key]);
  });
}

function useDebouncedValue(value: string, delay: number): string {
  const [debounced, setDebounced] = useState(value);
  useEffect(() => {
    const timer = window.setTimeout(() => setDebounced(value), delay);
    return () => window.clearTimeout(timer);
  }, [value, delay]);
  return debounced;
}

export function CatalogPage() {
  const [searchParams, setSearchParams] = useSearchParams();
  const values = useMemo(() => valuesFrom(searchParams), [searchParams]);
  const paramsKey = searchParams.toString();
  const debouncedKey = useDebouncedValue(paramsKey, 300);
  const [data, setData] = useState<CatalogPageData | null>(null);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState<unknown>(null);
  const [reload, setReload] = useState(0);
  const [categories, setCategories] = useState<Category[]>([]);
  const [filtersOpen, setFiltersOpen] = useState(false);

  useEffect(() => {
    let cancelled = false;
    listingsApi
      .categories()
      .then((result) => {
        if (!cancelled) {
          setCategories(result);
        }
      })
      .catch(() => {
        if (!cancelled) {
          setCategories([]);
        }
      });
    return () => {
      cancelled = true;
    };
  }, []);

  useEffect(() => {
    let cancelled = false;
    setLoading(true);
    setError(null);
    catalogApi
      .search(valuesFrom(new URLSearchParams(debouncedKey)))
      .then((result) => {
        if (!cancelled) {
          setData(result);
        }
      })
      .catch((reason: unknown) => {
        if (!cancelled) {
          setData(null);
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
  }, [debouncedKey, reload]);

  function update(patch: CatalogSearchParams, resetPage = true) {
    const next = new URLSearchParams(searchParams);
    for (const [key, value] of Object.entries(patch)) {
      if (value === undefined || value === '' || (key === 'sort' && value === 'newest')) {
        next.delete(key);
      } else {
        next.set(key, value);
      }
    }
    if (resetPage) {
      next.delete('page');
    }
    setSearchParams(next, { replace: true });
  }

  function clearFilters() {
    setSearchParams({}, { replace: true });
  }

  function goToPage(page: number) {
    update({ page: String(page) }, false);
  }

  const filters = (
    <SearchFilters
      idPrefix="filters"
      values={values}
      query={values.query ?? ''}
      onQueryChange={(query) => update({ query })}
      onChange={(patch) => update(patch)}
      onClear={clearFilters}
      categories={categories}
    />
  );

  const filtersActive = hasActiveFilters(values);
  const invalidFilter = isApiError(error) && error.code === 'MARKETPLACE_INVALID_FILTER';
  const pageNumber = data?.page ?? Number(values.page ?? 0);

  return (
    <section className="space-y-6">
      <header className="space-y-2">
        <h1>Catalog</h1>
        <p className="max-w-prose text-text-muted">
          Browse second-hand items from sellers. Search by keyword, filter by category or price, and open a
          listing to see all images and seller details.
        </p>
      </header>

      <div className="flex items-center justify-between gap-3 tablet:hidden">
        <p className="text-sm text-text-muted">
          {data ? `${data.totalElements} ${data.totalElements === 1 ? 'listing' : 'listings'}` : 'Loading listings'}
        </p>
        <Button
          variant="secondary"
          aria-expanded={filtersOpen}
          aria-controls="catalog-filter-drawer"
          onClick={() => setFiltersOpen(true)}
        >
          Filters
        </Button>
      </div>

      <div className="grid gap-6 tablet:grid-cols-[16rem_minmax(0,1fr)] wide:grid-cols-[16rem_minmax(0,1fr)_minmax(16rem,40rem)]">
        <aside className="hidden tablet:block" aria-label="Catalog filters">
          <div className="sticky top-24 rounded-md border border-border bg-surface p-4">{filters}</div>
        </aside>

        <div className="space-y-4">
          <div className="hidden items-center justify-between gap-3 tablet:flex">
            <p className="text-sm text-text-muted" aria-live="polite">
              {loading
                ? 'Loading listings'
                : data
                  ? `${data.totalElements} ${data.totalElements === 1 ? 'listing' : 'listings'}`
                  : 'Listings unavailable'}
            </p>
          </div>

          {error ? (
            invalidFilter ? (
              <Alert
                variant="danger"
                title="Filters not valid"
                action={
                  <Button variant="secondary" onClick={clearFilters}>
                    Clear filters
                  </Button>
                }
              >
                {isApiError(error) ? error.message : 'One or more filters are not valid.'}
              </Alert>
            ) : (
              <Alert
                variant="danger"
                title="Catalog unavailable"
                action={
                  <Button variant="secondary" onClick={() => setReload((value) => value + 1)}>
                    Try again
                  </Button>
                }
              >
                {isApiError(error) ? error.message : 'The catalog could not be loaded.'}
              </Alert>
            )
          ) : null}

          {loading ? (
            <div className="grid gap-4 tablet:grid-cols-2 desktop:grid-cols-3 wide:grid-cols-1" aria-label="Loading listings">
              {Array.from({ length: 6 }, (_, index) => (
                <Skeleton key={index} className="h-80 w-full" />
              ))}
            </div>
          ) : data && data.content.length === 0 ? (
            filtersActive ? (
              <EmptyState
                title="No listings match these filters."
                description="Try changing the search or clearing the filters."
                action={
                  <Button variant="secondary" onClick={clearFilters}>
                    Clear filters
                  </Button>
                }
              />
            ) : (
              <EmptyState
                title="No listings yet"
                description="When sellers publish listings they appear here."
                action={
                  <AppLink
                    to="/register"
                    className="inline-flex min-h-control items-center rounded-sm bg-primary px-4 text-sm font-medium text-on-primary no-underline hover:bg-primary-hover"
                  >
                    Be the first to sell
                  </AppLink>
                }
              />
            )
          ) : data ? (
            <>
              <ul className="grid gap-4 tablet:grid-cols-2 desktop:grid-cols-3 wide:grid-cols-1">
                {data.content.map((card) => (
                  <li key={card.id}>
                    <ListingCard card={card} />
                  </li>
                ))}
              </ul>

              <nav aria-label="Catalog pagination" className="flex flex-wrap items-center justify-between gap-3">
                <Button
                  variant="secondary"
                  disabled={pageNumber <= 0}
                  onClick={() => goToPage(pageNumber - 1)}
                >
                  Previous
                </Button>
                <p className="text-sm text-text-muted">
                  Page {Math.max(1, pageNumber + 1)} of {Math.max(1, data.totalPages)}
                </p>
                <Button
                  variant="secondary"
                  disabled={pageNumber + 1 >= data.totalPages}
                  onClick={() => goToPage(pageNumber + 1)}
                >
                  Next
                </Button>
              </nav>
            </>
          ) : null}
        </div>

        <aside
          aria-label="Catalog banner"
          className="tablet:col-span-2 wide:col-span-1 wide:col-start-3 wide:row-start-1"
        >
          <div className="wide:sticky wide:top-24">
            <BannerSlot slot="CATALOG_SIDE" />
          </div>
        </aside>
      </div>

      <Drawer
        open={filtersOpen}
        onOpenChange={setFiltersOpen}
        title="Filters"
        contentId="catalog-filter-drawer"
      >
        <SearchFilters
          idPrefix="mobile-filters"
          values={values}
          query={values.query ?? ''}
          onQueryChange={(query) => update({ query })}
          onChange={(patch) => update(patch)}
          onClear={() => {
            clearFilters();
            setFiltersOpen(false);
          }}
          categories={categories}
        />
      </Drawer>
    </section>
  );
}
