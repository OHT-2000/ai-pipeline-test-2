import { EmptyState } from '../../components/ui/EmptyState';
import { PlaceholderPage } from '../../components/pages/PlaceholderPage';
import { AppLink } from '../../components/ui/AppLink';

export function CatalogPage() {
  return (
    <PlaceholderPage
      title="Catalog"
      description="Search, filters and pagination arrive with the catalog feature. This page is a shell placeholder."
    >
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
    </PlaceholderPage>
  );
}
