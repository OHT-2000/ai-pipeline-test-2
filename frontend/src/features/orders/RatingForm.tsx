import { useEffect, useRef, useState, type FormEvent } from 'react';
import { Alert } from '../../components/ui/Alert';
import { Button } from '../../components/ui/Button';
import { isApiError } from '../../lib/errors';
import { ordersApi } from './ordersApi';
import type { OrderRating } from './orderTypes';
import { RatingStars } from './RatingStars';

export function RatingForm({ orderId, onRated }: { orderId: string; onRated: (rating: OrderRating) => void }) {
  const [stars, setStars] = useState(0);
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState<unknown>(null);
  const [notice, setNotice] = useState<string | null>(null);
  const [recorded, setRecorded] = useState(false);
  const errorRef = useRef<HTMLDivElement>(null);

  useEffect(() => {
    if (error) {
      errorRef.current?.focus();
    }
  }, [error]);

  async function submit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    if (stars < 1) {
      setError(new Error('Choose a star rating first.'));
      return;
    }
    setBusy(true);
    setError(null);
    try {
      const rating = await ordersApi.rate(orderId, stars);
      onRated({ stars: rating.stars, createdAt: rating.createdAt });
      setNotice('Thanks — your rating was saved.');
    } catch (reason: unknown) {
      setError(reason);
      if (isApiError(reason) && reason.code === 'MARKETPLACE_DUPLICATE_RATING') {
        setRecorded(true);
      }
    } finally {
      setBusy(false);
    }
  }

  return (
    <section aria-labelledby="rating-heading" className="space-y-3 rounded-md border border-border bg-surface p-4">
      <h2 id="rating-heading" className="text-xl">
        Rate this purchase
      </h2>
      {!recorded ? (
        <form className="space-y-3" onSubmit={(event) => void submit(event)}>
          <RatingStars value={stars} onChange={setStars} disabled={busy} />
          <Button type="submit" busy={busy} disabled={stars < 1}>
            Submit rating
          </Button>
        </form>
      ) : null}
      {notice ? (
        <div aria-live="polite">
          <Alert variant="success" title="Rating saved">
            {notice}
          </Alert>
        </div>
      ) : null}
      {error ? (
        <div ref={errorRef} tabIndex={-1} className="focus-ring rounded-md">
          <Alert variant="danger" title="Rating not saved">
            {isApiError(error) ? error.message : error instanceof Error ? error.message : 'Try again.'}
          </Alert>
        </div>
      ) : null}
    </section>
  );
}
