import { AppLink } from '../ui/AppLink';

export function NotFoundPage() {
  return (
    <div className="flex flex-col gap-4">
      <h1 className="text-3xl">Page not found</h1>
      <p className="text-base text-text">
        This page or listing is not available. Check the address or continue from the home page.
      </p>
      <div className="flex flex-wrap gap-4">
        <AppLink to="/">Go to home</AppLink>
        <AppLink to="/catalog">Browse the catalog</AppLink>
      </div>
    </div>
  );
}
