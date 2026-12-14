import { useEffect, useRef } from 'react';
import { Alert } from '../../components/ui/Alert';

export interface AuthErrorSummaryProps {
  title: string;
  message: string;
  correlationId?: string;
}

export function AuthErrorSummary({ title, message, correlationId }: AuthErrorSummaryProps) {
  const ref = useRef<HTMLDivElement>(null);

  useEffect(() => {
    ref.current?.focus();
  }, [message, correlationId]);

  return (
    <div ref={ref} tabIndex={-1} className="focus-ring rounded-md">
      <Alert variant="danger" title={title}>
        <p>{message}</p>
        {correlationId ? (
          <p className="mt-1 text-sm text-text-muted">Correlation id: {correlationId}</p>
        ) : null}
      </Alert>
    </div>
  );
}
