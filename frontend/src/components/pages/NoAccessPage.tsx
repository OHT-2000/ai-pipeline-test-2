import { AppLink } from '../ui/AppLink';

export function NoAccessPage() {
  return (
    <div className="flex flex-col gap-4">
      <h1 className="text-3xl">No access</h1>
      <p className="text-base text-text">
        You do not have permission to view this page. If you think this is a mistake, contact an
        administrator.
      </p>
      <AppLink to="/">Go to home</AppLink>
    </div>
  );
}
