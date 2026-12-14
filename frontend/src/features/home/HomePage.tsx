import { useLocation } from 'react-router-dom';
import { AppLink } from '../../components/ui/AppLink';
import { EmptyState } from '../../components/ui/EmptyState';
import { BannerSlot } from '../../components/layout/BannerSlot';
import { useAuth } from '../../lib/auth';

export function HomePage() {
  const location = useLocation();
  const { isAuthenticated, hasRole } = useAuth();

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

      <BannerSlot label="Home hero" />

      <section aria-labelledby="latest-listings-heading" className="flex flex-col gap-4">
        <h2 id="latest-listings-heading" className="text-2xl">
          Latest listings
        </h2>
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
      </section>
    </div>
  );
}
