import { useEffect, useRef } from 'react';
import { Alert } from '../ui/Alert';

export interface ErrorSummaryItem {
  fieldId: string;
  message: string;
}

export interface ErrorSummaryProps {
  title: string;
  message: string;
  correlationId?: string;
  items?: ErrorSummaryItem[];
}

export function ErrorSummary({ title, message, correlationId, items = [] }: ErrorSummaryProps) {
  const ref = useRef<HTMLDivElement>(null);
  const signature = `${message}|${correlationId ?? ''}|${items.map((item) => `${item.fieldId}:${item.message}`).join('|')}`;

  useEffect(() => {
    ref.current?.focus();
  }, [signature]);

  return (
    <div ref={ref} tabIndex={-1} className="focus-ring rounded-md">
      <Alert variant="danger" title={title}>
        <p>{message}</p>
        {items.length > 0 ? (
          <ul className="mt-2 flex list-disc flex-col gap-1 pl-5">
            {items.map((item) => (
              <li key={item.fieldId}>
                <a
                  href={`#${item.fieldId}`}
                  className="text-text underline underline-offset-2"
                  onClick={(event) => {
                    event.preventDefault();
                    document.getElementById(item.fieldId)?.focus();
                  }}
                >
                  {item.message}
                </a>
              </li>
            ))}
          </ul>
        ) : null}
        {correlationId ? (
          <p className="mt-1 text-sm text-text-muted">Correlation id: {correlationId}</p>
        ) : null}
      </Alert>
    </div>
  );
}
