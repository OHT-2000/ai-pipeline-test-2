import { Component, useEffect, type ErrorInfo, type ReactNode } from 'react';
import { Button } from '../ui/Button';

interface ErrorFallbackProps {
  correlationId: string;
  onRetry: () => void;
}

function ErrorFallback({ correlationId, onRetry }: ErrorFallbackProps) {
  useEffect(() => {
    document.title = 'Something went wrong — Marketplace';
    const heading = document.getElementById('error-heading');
    heading?.focus();
  }, []);

  return (
    <main id="main" className="mx-auto flex max-w-xl flex-col gap-4 p-8">
      <h1 id="error-heading" tabIndex={-1} className="text-3xl">
        Something went wrong
      </h1>
      <p className="text-base text-text">
        The page could not be displayed. Try again, or return to the home page.
      </p>
      <p className="text-sm text-text-muted">
        Correlation id: <span className="font-mono">{correlationId}</span>
      </p>
      <div className="flex flex-wrap gap-3">
        <Button onClick={onRetry}>Try again</Button>
        <a
          href="/"
          className="inline-flex min-h-control items-center rounded-sm border border-border-control px-4 text-sm font-medium text-text no-underline"
        >
          Go to home
        </a>
      </div>
    </main>
  );
}

interface ErrorBoundaryProps {
  children: ReactNode;
}

interface ErrorBoundaryState {
  hasError: boolean;
  correlationId: string;
}

function createCorrelationId(): string {
  if (typeof crypto !== 'undefined' && typeof crypto.randomUUID === 'function') {
    return `web-${crypto.randomUUID()}`;
  }
  return `web-${Date.now()}`;
}

export class ErrorBoundary extends Component<ErrorBoundaryProps, ErrorBoundaryState> {
  state: ErrorBoundaryState = { hasError: false, correlationId: '' };

  static getDerivedStateFromError(): Partial<ErrorBoundaryState> {
    return { hasError: true, correlationId: createCorrelationId() };
  }

  componentDidCatch(_error: Error, _info: ErrorInfo): void {
    // The safe fallback and correlation id are rendered; internals stay out of the UI.
  }

  render(): ReactNode {
    if (this.state.hasError) {
      return (
        <ErrorFallback
          correlationId={this.state.correlationId}
          onRetry={() => this.setState({ hasError: false, correlationId: '' })}
        />
      );
    }
    return this.props.children;
  }
}
