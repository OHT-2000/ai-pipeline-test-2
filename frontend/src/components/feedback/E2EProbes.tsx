import { useEffect, useState } from 'react';
import { useLocation } from 'react-router-dom';
import { apiClient } from '../../lib/apiClient';
import type { ApiError } from '../../lib/errors';
import { ErrorDetail } from './ErrorDetail';

const ENABLED = import.meta.env.VITE_AUTH_STUB === 'true';

function DependencyProbe() {
  useEffect(() => {
    apiClient.get('/health').catch(() => {});
  }, []);
  return null;
}

function ErrorProbe({ kind }: { kind: string }) {
  const [error, setError] = useState<ApiError | null>(null);
  useEffect(() => {
    apiClient
      .get(`/probe?kind=${encodeURIComponent(kind)}`)
      .catch((reason: unknown) => setError(reason as ApiError));
  }, [kind]);
  return (
    <div className="mb-6">
      {error ? <ErrorDetail error={error} /> : <p role="status">Loading error fixture…</p>}
    </div>
  );
}

/**
 * Browser-test fixtures for the dependency and error scenarios. They render only
 * in the e2e build (`VITE_AUTH_STUB=true`) and only when the query flag is set.
 */
export function E2EProbes() {
  const location = useLocation();
  if (!ENABLED) {
    return null;
  }
  const params = new URLSearchParams(location.search);
  const dependency = params.get('dependency');
  const errorProbe = params.get('errorprobe');
  if (!dependency && !errorProbe) {
    return null;
  }
  return (
    <>
      {dependency ? <DependencyProbe /> : null}
      {errorProbe ? <ErrorProbe kind={errorProbe} /> : null}
    </>
  );
}
