import { useEffect, useState } from 'react';
import { useParams } from 'react-router-dom';
import { Alert } from '../../components/ui/Alert';
import { AppLink } from '../../components/ui/AppLink';
import { Button } from '../../components/ui/Button';
import { NotFoundPage } from '../../components/pages/NotFoundPage';
import { Skeleton } from '../../components/ui/Skeleton';
import { formatMoneyMinor, isApiError } from '../../lib/errors';
import { OrderStatusBadge } from './OrderStatusBadge';
import { PaymentPanel } from './PaymentPanel';
import { RatingForm } from './RatingForm';
import { ordersApi } from './ordersApi';
import type { OrderView } from './orderTypes';

function formatDate(value: string | null): string | null {
  return value
    ? new Intl.DateTimeFormat('en', { dateStyle: 'medium', timeStyle: 'short' }).format(new Date(value))
    : null;
}

function AmountRow({ label, value }: { label: string; value: number }) {
  return (
    <div className="flex items-center justify-between gap-4 border-b border-border py-2 last:border-0">
      <dt>{label}</dt>
      <dd className="font-medium tabular-nums">{formatMoneyMinor(value)}</dd>
    </div>
  );
}

export function OrderDetailPage() {
  const { id } = useParams<{ id: string }>();
  const [order, setOrder] = useState<OrderView | null>(null);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState<unknown>(null);
  const [reload, setReload] = useState(0);
  const [ratingNotice, setRatingNotice] = useState<string | null>(null);

  useEffect(() => {
    if (!id) {
      setLoading(false);
      return;
    }
    let cancelled = false;
    setLoading(true);
    setError(null);
    ordersApi
      .detail(id)
      .then((result) => {
        if (!cancelled) {
          setOrder(result);
          document.title = `Order — ${result.listingTitle}`;
        }
      })
      .catch((reason: unknown) => {
        if (!cancelled) {
          setOrder(null);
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
  }, [id, reload]);

  if (!id || (isApiError(error) && (error.status === 404 || error.code === 'MARKETPLACE_NOT_FOUND'))) {
    return <NotFoundPage />;
  }

  if (loading) {
    return (
      <section className="space-y-4">
        <h1 className="text-3xl">Order</h1>
        <Skeleton className="h-8 w-1/2" label="Loading order" />
        <Skeleton className="h-64 w-full" label="Loading order" />
      </section>
    );
  }

  if (error || !order) {
    return (
      <section className="space-y-4">
        <h1 className="text-3xl">Order</h1>
        <Alert
          variant="danger"
          title="Order unavailable"
          action={
            <Button variant="secondary" onClick={() => setReload((value) => value + 1)}>
              Try again
            </Button>
          }
        >
          {isApiError(error) ? error.message : 'This order could not be loaded.'}
        </Alert>
      </section>
    );
  }

  return (
    <section className="space-y-6">
      <div className="flex flex-wrap items-center gap-2 text-sm">
        <AppLink to="/orders" className="focus-ring rounded-sm">
          Back to orders
        </AppLink>
        <OrderStatusBadge status={order.status} />
      </div>

      <div className="grid gap-6 desktop:grid-cols-[minmax(0,1.4fr)_minmax(18rem,0.6fr)]">
        <div className="space-y-4">
          <div>
            <p className="text-sm text-text-muted">Order {order.id}</p>
            <h1 className="text-3xl">{order.listingTitle}</h1>
            <p className="mt-1 text-sm text-text-muted">
              {order.origin === 'AUCTION_WIN' ? 'Auction win' : 'Buy now'} · Created{' '}
              {formatDate(order.createdAt)}
            </p>
          </div>

          <section aria-labelledby="breakdown-heading" className="rounded-md border border-border bg-surface p-4">
            <h2 id="breakdown-heading" className="text-xl">
              Order total
            </h2>
            <dl className="mt-2 text-sm">
              <AmountRow label="Item price" value={order.itemPrice.amountMinor} />
              <AmountRow label="Fee" value={order.fee.amountMinor} />
              <div className="flex items-center justify-between gap-4 pt-3 text-base font-semibold">
                <dt>Total</dt>
                <dd className="tabular-nums">{formatMoneyMinor(order.total.amountMinor)}</dd>
              </div>
            </dl>
            <p className="mt-3 text-sm font-medium">Simulated payment — no money moves.</p>
          </section>

          <section aria-labelledby="timeline-heading" className="rounded-md border border-border bg-surface p-4">
            <h2 id="timeline-heading" className="text-xl">
              Payment and delivery
            </h2>
            <dl className="mt-2 space-y-2 text-sm">
              <div className="flex flex-wrap justify-between gap-2">
                <dt>Payment due</dt>
                <dd>{formatDate(order.paymentDueAt) ?? '—'}</dd>
              </div>
              <div className="flex flex-wrap justify-between gap-2">
                <dt>Paid</dt>
                <dd>{formatDate(order.paidAt) ?? 'Not paid'}</dd>
              </div>
              <div className="flex flex-wrap justify-between gap-2">
                <dt>Completed</dt>
                <dd>{formatDate(order.completedAt) ?? 'Not completed'}</dd>
              </div>
              {order.payment ? (
                <div className="flex flex-wrap justify-between gap-2">
                  <dt>Payment</dt>
                  <dd>
                    {order.payment.provider === 'SIMULATED' ? 'Simulated' : order.payment.provider} ·{' '}
                    {order.payment.status === 'CAPTURED' ? 'Captured' : order.payment.status}
                  </dd>
                </div>
              ) : null}
            </dl>
          </section>

          <PaymentPanel order={order} onUpdated={setOrder} onReload={() => setReload((value) => value + 1)} />

          {order.canRate ? (
            <RatingForm
              orderId={order.id}
              onRated={(rating) => {
                setOrder((current) => (current ? { ...current, rating, canRate: false } : current));
                setRatingNotice('Thanks — your rating was saved.');
              }}
            />
          ) : null}

          {ratingNotice ? (
            <div aria-live="polite">
              <Alert variant="success" title="Rating saved">
                {ratingNotice}
              </Alert>
            </div>
          ) : null}

          {order.rating ? (
            <Alert variant="info" title="Your rating">
              You rated this purchase {order.rating.stars} out of 5 on {formatDate(order.rating.createdAt)}.
            </Alert>
          ) : null}
        </div>

        <aside className="space-y-4">
          <section aria-labelledby="parties-heading" className="rounded-md border border-border bg-surface p-4">
            <h2 id="parties-heading" className="text-xl">
              People
            </h2>
            <dl className="mt-2 space-y-3 text-sm">
              <div>
                <dt className="font-medium">Buyer</dt>
                <dd>{order.buyer.displayName}</dd>
              </div>
              <div>
                <dt className="font-medium">Seller</dt>
                <dd>{order.seller.displayName}</dd>
              </div>
            </dl>
          </section>

          <section aria-labelledby="contact-heading" className="rounded-md border border-border bg-surface p-4">
            <h2 id="contact-heading" className="text-xl">
              Contact details
            </h2>
            {order.counterpartyContact ? (
              <dl className="mt-2 space-y-2 text-sm">
                {order.counterpartyContact.email ? (
                  <div>
                    <dt className="font-medium">Email</dt>
                    <dd>
                      <a className="focus-ring rounded-sm" href={`mailto:${order.counterpartyContact.email}`}>
                        {order.counterpartyContact.email}
                      </a>
                    </dd>
                  </div>
                ) : null}
                {order.counterpartyContact.phone ? (
                  <div>
                    <dt className="font-medium">Phone</dt>
                    <dd>
                      <a className="focus-ring rounded-sm" href={`tel:${order.counterpartyContact.phone}`}>
                        {order.counterpartyContact.phone}
                      </a>
                    </dd>
                  </div>
                ) : null}
              </dl>
            ) : (
              <p className="mt-2 text-sm text-text-muted">
                Contact details become available after the order is paid.
              </p>
            )}
          </section>
        </aside>
      </div>
    </section>
  );
}
