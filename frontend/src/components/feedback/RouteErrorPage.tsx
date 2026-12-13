import { useEffect, useState } from 'react';
import { isRouteErrorResponse, useRouteError } from 'react-router-dom';
import { AppLink } from '../ui/AppLink';
import { Button } from '../ui/Button';

function correlationId(): string {
  if (typeof crypto !== 'undefined' && typeof crypto.randomUUID === 'function') {
    return `web-${crypto.randomUUID()}`;
  }
  return `web-${Date.now()}`;
}

export function RouteErrorPage() {
  const error = useRouteError();
  const [id] = useState(correlationId);

  useEffect(() => {
    document.title = 'Something went wrong — Marketplace';
    document.getElementById('route-error-heading')?.focus();
    console.error('[ui] route render error', { correlationId: id });
  }, [id]);

  const status = isRouteErrorResponse(error) ? error.status : null;

  return (
    <main id="main" className="mx-auto flex max-w-xl flex-col gap-4 p-8">
      <h1 id="route-error-heading" tabIndex={-1} className="text-3xl">
        Something went wrong
      </h1>
      <p className="text-base text-text">
        {status === 404
          ? 'This page or listing is not available.'
          : 'The page could not be displayed. Reload the page, or return to the home page.'}
      </p>
      <p className="text-sm text-text-muted">
        Correlation id: <span className="font-mono">{id}</span>
      </p>
      <div className="flex flex-wrap gap-3">
        <Button onClick={() => window.location.reload()}>Reload</Button>
        <AppLink
          to="/"
          className="inline-flex min-h-control items-center rounded-sm border border-border-control px-4 text-sm font-medium text-text no-underline"
        >
          Go to home
        </AppLink>
      </div>
    </main>
  );
}
