import { ErrorSummary, type ErrorSummaryItem } from '../../components/feedback/ErrorSummary';

export interface AuthErrorSummaryProps {
  title: string;
  message: string;
  correlationId?: string;
  items?: ErrorSummaryItem[];
}

export function AuthErrorSummary({ title, message, correlationId, items }: AuthErrorSummaryProps) {
  return <ErrorSummary title={title} message={message} correlationId={correlationId} items={items} />;
}
