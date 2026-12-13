import { useEffect, useState } from 'react';
import {
  getDependencyState,
  retryDependency,
  subscribeDependency,
  type DependencyState,
} from '../../lib/dependencyStatus';
import { Alert } from '../ui/Alert';
import { Button } from '../ui/Button';

export function DependencyBanner() {
  const [state, setState] = useState<DependencyState>(getDependencyState());

  useEffect(() => subscribeDependency(setState), []);

  if (!state.visible) {
    return null;
  }

  return (
    <div className="mx-auto w-full max-w-container px-4 pt-4 desktop:px-6">
      <Alert
        variant="danger"
        title="Service unavailable"
        action={
          <Button variant="secondary" onClick={() => void retryDependency()} busy={state.retrying}>
            Retry
          </Button>
        }
      >
        The service is temporarily unavailable. Your changes were not saved.
        {state.correlationId ? (
          <span className="mt-2 block font-mono text-xs text-text-muted">
            Correlation id: {state.correlationId}
          </span>
        ) : null}
      </Alert>
    </div>
  );
}
