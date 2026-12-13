import type { ApiError } from '../../lib/errors';
import { Button } from '../ui/Button';

export interface ErrorDetailProps {
  error: ApiError;
  onRetry?: () => void;
  retryLabel?: string;
}

/**
 * Persistent, safe error surface: mapped message plus the stable code and
 * correlation id that support can use. Server prose is never rendered.
 */
export function ErrorDetail({ error, onRetry, retryLabel = 'Try again' }: ErrorDetailProps) {
  return (
    <div
      role="alert"
      className="flex flex-col gap-2 rounded-md border border-danger/40 bg-danger-surface p-4 text-text"
    >
      <p className="text-sm font-semibold">{error.message}</p>
      <p className="font-mono text-xs text-text-muted">
        Code: {error.code}
        {error.correlationId ? ` · Correlation id: ${error.correlationId}` : ''}
      </p>
      {onRetry ? (
        <div>
          <Button variant="secondary" onClick={onRetry}>
            {retryLabel}
          </Button>
        </div>
      ) : null}
    </div>
  );
}
