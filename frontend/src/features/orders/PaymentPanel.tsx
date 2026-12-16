import { useEffect, useRef, useState } from 'react';
import { Alert } from '../../components/ui/Alert';
import { Button } from '../../components/ui/Button';
import { ConfirmDialog } from '../../components/ui/ConfirmDialog';
import { useAuth } from '../../lib/auth';
import { isApiError } from '../../lib/errors';
import { ordersApi } from './ordersApi';
import type { OrderView } from './orderTypes';

type Action = 'pay' | 'cancel' | 'confirm';

const TERMINAL_PAYMENT_CODES = new Set([
  'MARKETPLACE_PAYMENT_WINDOW_CLOSED',
  'MARKETPLACE_INVALID_STATE_TRANSITION',
  'MARKETPLACE_IDEMPOTENCY_CONFLICT',
]);

export function PaymentPanel({
  order,
  onUpdated,
  onReload,
}: {
  order: OrderView;
  onUpdated: (order: OrderView) => void;
  onReload: () => void;
}) {
  const { user } = useAuth();
  const [action, setAction] = useState<Action | null>(null);
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState<unknown>(null);
  const [notice, setNotice] = useState<string | null>(null);
  const [paymentBlocked, setPaymentBlocked] = useState(false);
  const errorRef = useRef<HTMLDivElement>(null);
  const isBuyer = user?.id === order.buyer.id;

  useEffect(() => {
    setPaymentBlocked(false);
    setError(null);
    setNotice(null);
  }, [order.id]);

  useEffect(() => {
    if (error) {
      errorRef.current?.focus();
    }
  }, [error]);

  if (!isBuyer) {
    return null;
  }

  async function run(selected: Action) {
    setBusy(true);
    setError(null);
    setNotice(null);
    try {
      const updated =
        selected === 'pay'
          ? await ordersApi.pay(order.id)
          : selected === 'cancel'
            ? await ordersApi.cancel(order.id)
            : await ordersApi.confirmReceipt(order.id);
      onUpdated(updated);
      setAction(null);
      setNotice(
        selected === 'pay'
          ? 'Payment captured. This order is now paid.'
          : selected === 'cancel'
            ? 'Order cancelled.'
            : 'Receipt confirmed. This order is complete.',
      );
    } catch (reason: unknown) {
      setError(reason);
      setAction(null);
      if (selected === 'pay' && isApiError(reason)) {
        setPaymentBlocked(TERMINAL_PAYMENT_CODES.has(reason.code) || reason.status >= 500);
      }
    } finally {
      setBusy(false);
    }
  }

  return (
    <section aria-labelledby="payment-heading" className="space-y-3 rounded-md border border-border bg-surface p-4">
      <h2 id="payment-heading" className="text-xl">
        Payment
      </h2>
      <p className="rounded-sm bg-surface-muted p-3 text-sm font-medium">
        Simulated payment — no money moves.
      </p>

      {notice ? (
        <div aria-live="polite">
          <Alert variant="success" title="Updated">
            {notice}
          </Alert>
        </div>
      ) : null}
      {error ? (
        <div ref={errorRef} tabIndex={-1} className="focus-ring rounded-md">
          <Alert variant="danger" title="Payment action failed">
            {isApiError(error) ? error.message : 'The action could not be completed. Try again.'}
          </Alert>
        </div>
      ) : null}

      {order.status === 'AWAITING_PAYMENT' ? (
        <div className="flex flex-wrap gap-2">
          {!paymentBlocked ? (
            <Button onClick={() => setAction('pay')} busy={busy}>
              Pay now
            </Button>
          ) : null}
          <Button variant="secondary" onClick={() => setAction('cancel')} busy={busy}>
            Cancel order
          </Button>
        </div>
      ) : null}
      {paymentBlocked ? (
        <Button variant="secondary" onClick={onReload}>
          Reload order
        </Button>
      ) : null}
      {order.status === 'PAID' ? (
        <Button onClick={() => setAction('confirm')} busy={busy}>
          Confirm receipt
        </Button>
      ) : null}
      {order.status === 'COMPLETED' ? <p className="text-sm text-text-muted">This order is complete.</p> : null}
      {order.status === 'CANCELLED' ? <p className="text-sm text-text-muted">This order was cancelled.</p> : null}
      {order.status === 'EXPIRED' ? (
        <p className="text-sm text-text-muted">The payment window closed and this order expired.</p>
      ) : null}

      <ConfirmDialog
        open={action === 'pay'}
        onOpenChange={(open) => !open && setAction(null)}
        title="Pay for this order?"
        description="This is a simulated payment. No money moves and the order will be marked paid."
        confirmLabel="Pay now"
        onConfirm={() => void run('pay')}
        busy={busy}
      />
      <ConfirmDialog
        open={action === 'cancel'}
        onOpenChange={(open) => !open && setAction(null)}
        title={`Cancel the order for ${order.listingTitle}?`}
        description="The listing will be released and this order will remain in your history as cancelled."
        confirmLabel="Cancel order"
        onConfirm={() => void run('cancel')}
        busy={busy}
        destructive
        preventOutsideClose
      />
      <ConfirmDialog
        open={action === 'confirm'}
        onOpenChange={(open) => !open && setAction(null)}
        title="Confirm receipt?"
        description="Confirm only after you have received the item. This completes the order and lets you rate the purchase."
        confirmLabel="Confirm receipt"
        onConfirm={() => void run('confirm')}
        busy={busy}
      />
    </section>
  );
}
