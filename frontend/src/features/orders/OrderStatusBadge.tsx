import type { OrderStatus } from './orderTypes';

const LABELS: Record<OrderStatus, string> = {
  AWAITING_PAYMENT: 'Awaiting payment',
  PAID: 'Paid',
  COMPLETED: 'Completed',
  CANCELLED: 'Cancelled',
  EXPIRED: 'Expired',
};

export function OrderStatusBadge({ status }: { status: OrderStatus }) {
  return (
    <span className="inline-flex items-center rounded-full border border-border bg-surface-muted px-3 py-1 text-sm font-semibold">
      {LABELS[status]}
    </span>
  );
}
