import { useEffect, useState } from 'react';
import { useSearchParams } from 'react-router-dom';
import { Alert } from '../../components/ui/Alert';
import { AppLink } from '../../components/ui/AppLink';
import { Button } from '../../components/ui/Button';
import { EmptyState } from '../../components/ui/EmptyState';
import { Skeleton } from '../../components/ui/Skeleton';
import { formatMoneyMinor, isApiError } from '../../lib/errors';
import { OrderStatusBadge } from './OrderStatusBadge';
import { ordersApi } from './ordersApi';
import type { OrderPage, OrderRole, OrderStatus } from './orderTypes';

const STATUS_OPTIONS: Array<{ value: OrderStatus | ''; label: string }> = [
  { value: '', label: 'All statuses' },
  { value: 'AWAITING_PAYMENT', label: 'Awaiting payment' },
  { value: 'PAID', label: 'Paid' },
  { value: 'COMPLETED', label: 'Completed' },
  { value: 'CANCELLED', label: 'Cancelled' },
  { value: 'EXPIRED', label: 'Expired' },
];

function formatDate(value: string): string {
  return new Intl.DateTimeFormat('en', { dateStyle: 'medium', timeStyle: 'short' }).format(new Date(value));
}

export function OrdersPage() {
  const [params, setParams] = useSearchParams();
  const role: OrderRole = params.get('role') === 'seller' ? 'seller' : 'buyer';
  const status = (params.get('status') ?? '') as OrderStatus | '';
  const page = Math.max(0, Number.parseInt(params.get('page') ?? '0', 10) || 0);
  const [data, setData] = useState<OrderPage | null>(null);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState<unknown>(null);
  const [reload, setReload] = useState(0);

  useEffect(() => {
    let cancelled = false;
    setLoading(true);
    setError(null);
    ordersApi
      .list(role, status, page)
      .then((result) => {
        if (!cancelled) {
          setData(result);
        }
      })
      .catch((reason: unknown) => {
        if (!cancelled) {
          setError(reason);
        }
      })
      .finally(() => {
        if (!cancelled) {
          setLoading(false);
        }
      });
    return () => {
      cancelled = true;
    };
  }, [role, status, page, reload]);

  function update(next: { role?: OrderRole; status?: OrderStatus | ''; page?: number }) {
    const updated = new URLSearchParams(params);
    if (next.role !== undefined) {
      updated.set('role', next.role);
    }
    if (next.status !== undefined) {
      if (next.status) {
        updated.set('status', next.status);
      } else {
        updated.delete('status');
      }
    }
    if (next.page !== undefined) {
      updated.set('page', String(next.page));
    }
    setParams(updated, { replace: true });
  }

  return (
    <section className="space-y-5">
      <div className="flex flex-wrap items-end justify-between gap-3">
        <div>
          <h1>Orders</h1>
          <p className="text-sm text-text-muted">Purchases and sales with simulated payment.</p>
        </div>
        <label className="flex flex-col gap-1 text-sm font-medium">
          Status
          <select
            className="focus-ring min-h-control rounded-sm border border-border-control bg-surface px-3 py-2"
            value={status}
            onChange={(event) => update({ status: event.target.value as OrderStatus | '', page: 0 })}
          >
            {STATUS_OPTIONS.map((option) => (
              <option key={option.value || 'all'} value={option.value}>
                {option.label}
              </option>
            ))}
          </select>
        </label>
      </div>

      <div role="tablist" aria-label="Order role" className="flex flex-wrap gap-2">
        {(['buyer', 'seller'] as const).map((value) => (
          <button
            key={value}
            type="button"
            role="tab"
            aria-selected={role === value}
            className={`focus-ring min-h-control rounded-sm border px-4 py-2 text-sm font-medium ${
              role === value ? 'border-primary bg-primary text-on-primary' : 'border-border-control bg-surface'
            }`}
            onClick={() => update({ role: value, page: 0 })}
          >
            {value === 'buyer' ? 'Purchases' : 'Sales'}
          </button>
        ))}
      </div>

      {error ? (
        <Alert
          variant="danger"
          title="Orders unavailable"
          action={
            <Button variant="secondary" onClick={() => setReload((value) => value + 1)}>
              Try again
            </Button>
          }
        >
          {isApiError(error) ? error.message : 'Your orders could not be loaded.'}
        </Alert>
      ) : null}

      {loading ? (
        <div className="space-y-3">
          <Skeleton className="h-28 w-full" label="Loading orders" />
          <Skeleton className="h-28 w-full" label="Loading orders" />
        </div>
      ) : null}

      {!loading && data && data.content.length === 0 ? (
        <EmptyState
          title={role === 'buyer' ? 'No purchases yet' : 'No sales yet'}
          description={
            role === 'buyer'
              ? 'Buy-now purchases and auction wins will appear here.'
              : 'Orders from buyers will appear here.'
          }
          action={<AppLink to="/catalog">Browse the catalog</AppLink>}
        />
      ) : null}

      {!loading && data && data.content.length > 0 ? (
        <ul className="space-y-3">
          {data.content.map((order) => (
            <li key={order.id}>
              <article className="rounded-md border border-border bg-surface p-4">
                <div className="flex flex-wrap items-start justify-between gap-3">
                  <div className="min-w-0">
                    <h2 className="text-lg font-semibold">
                      <AppLink to={`/orders/${order.id}`} className="text-text no-underline hover:underline">
                        {order.listingTitle}
                      </AppLink>
                    </h2>
                    <p className="text-sm text-text-muted">
                      {role === 'buyer' ? 'Seller' : 'Buyer'}: {order.counterparty.displayName}
                    </p>
                    <p className="text-sm text-text-muted">Created {formatDate(order.createdAt)}</p>
                  </div>
                  <div className="flex flex-col items-start gap-2 sm:items-end">
                    <OrderStatusBadge status={order.status} />
                    <p className="text-lg font-semibold tabular-nums">{formatMoneyMinor(order.total.amountMinor)}</p>
                  </div>
                </div>
                <div className="mt-3 flex flex-wrap items-center justify-between gap-2 border-t border-border pt-3 text-sm">
                  <span className="text-text-muted">
                    {order.status === 'AWAITING_PAYMENT'
                      ? `Payment due ${formatDate(order.paymentDueAt)}`
                      : 'Simulated payment — no money moves'}
                  </span>
                  <AppLink to={`/orders/${order.id}`} className="focus-ring rounded-sm font-medium text-primary">
                    View order
                  </AppLink>
                </div>
              </article>
            </li>
          ))}
        </ul>
      ) : null}

      {data && data.totalPages > 1 ? (
        <nav aria-label="Order pages" className="flex items-center justify-between gap-3">
          <Button variant="secondary" disabled={page <= 0} onClick={() => update({ page: page - 1 })}>
            Previous
          </Button>
          <p className="text-sm text-text-muted">
            Page {data.page + 1} of {data.totalPages}
          </p>
          <Button
            variant="secondary"
            disabled={page + 1 >= data.totalPages}
            onClick={() => update({ page: page + 1 })}
          >
            Next
          </Button>
        </nav>
      ) : null}
    </section>
  );
}
