import { useCallback, useEffect, useRef, useState } from 'react';
import { useLocation, useNavigate } from 'react-router-dom';
import { Alert } from '../../components/ui/Alert';
import { AppLink } from '../../components/ui/AppLink';
import { Button } from '../../components/ui/Button';
import { useAuth } from '../../lib/auth';
import { cn } from '../../lib/cn';
import { formatMoneyMinor, isApiError } from '../../lib/errors';
import { formatWait, retryDelayFor } from '../../lib/retryAfter';
import type { CatalogDetail } from '../catalog/catalogTypes';
import type { Money } from '../listings/listingTypes';
import { biddingApi } from './biddingApi';
import type { AuctionStateEvent, BidEvent, ClosedEvent } from './biddingTypes';
import { BuyNowButton } from './BuyNowButton';
import { Countdown } from './Countdown';
import { MoneyInput, parseAmountMinor } from './MoneyInput';
import { useListingEvents } from './useListingEvents';

export interface BidPanelProps {
  detail: CatalogDetail;
  /** Refetches the authoritative listing detail. */
  onRefresh?: () => void;
  /** Called whenever a new bid is accepted so the history can refetch. */
  onBidRecorded?: () => void;
}

interface AuctionState {
  currentHighBid: Money | null;
  bidCount: number;
  minimumNextBid: Money | null;
  auctionStatus: string;
  listingStatus: string;
  reserveMet: boolean;
  endsAt: string | null;
  timeRemainingSeconds: number;
  buyNowPrice: Money | null;
  startPrice: Money | null;
  minimumIncrement: Money | null;
}

const BID_FIELD_ID = 'bid-amount';
const BID_ERROR_CODES = new Set([
  'MARKETPLACE_BID_TOO_LOW',
  'MARKETPLACE_BID_OUTBID',
  'MARKETPLACE_VALIDATION_FAILED',
]);

function money(amountMinor: number): Money {
  return { amountMinor, currency: 'EUR' };
}

function minimumNext(state: {
  bidCount: number;
  currentHighBid: Money | null;
  startPrice: Money | null;
  minimumIncrement: Money | null;
}): Money | null {
  if (state.bidCount === 0 || !state.currentHighBid) {
    return state.startPrice;
  }
  if (!state.minimumIncrement) {
    return null;
  }
  return money(state.currentHighBid.amountMinor + state.minimumIncrement.amountMinor);
}

function fromDetail(detail: CatalogDetail): AuctionState {
  const auction = detail.auction;
  const state: AuctionState = {
    currentHighBid: detail.currentHighBid,
    bidCount: detail.bidCount,
    minimumNextBid: null,
    auctionStatus: auction?.status ?? 'CLOSED_UNSOLD',
    listingStatus: detail.status,
    reserveMet: detail.reserveMet,
    endsAt: detail.endsAt,
    timeRemainingSeconds: detail.timeRemainingSeconds ?? 0,
    buyNowPrice: auction?.buyNowPrice ?? null,
    startPrice: auction?.startPrice ?? null,
    minimumIncrement: auction?.minimumIncrement ?? null,
  };
  state.minimumNextBid = minimumNext(state);
  return state;
}

function formatEndsAt(value: string | null): string | null {
  if (!value) {
    return null;
  }
  return new Intl.DateTimeFormat('en', { dateStyle: 'medium', timeStyle: 'short' }).format(new Date(value));
}

/**
 * Auction panel with bid form, buy-now, countdown and live updates (FR-714, AC-065, AC-081, AC-082, AC-083).
 */
export function BidPanel({ detail, onRefresh, onBidRecorded }: BidPanelProps) {
  const { isAuthenticated, user } = useAuth();
  const location = useLocation();
  const navigate = useNavigate();
  const amountRef = useRef<HTMLInputElement>(null);
  const lastAnnouncedBidRef = useRef<string | null>(null);

  const [state, setState] = useState<AuctionState>(() => fromDetail(detail));
  const [amount, setAmount] = useState('');
  const [fieldError, setFieldError] = useState<string | null>(null);
  const [panelError, setPanelError] = useState<{ message: string; signIn: boolean } | null>(null);
  const [announcement, setAnnouncement] = useState('');
  const [submitting, setSubmitting] = useState(false);
  const [retrySeconds, setRetrySeconds] = useState(0);
  const [ended, setEnded] = useState(() => (detail.timeRemainingSeconds ?? 0) <= 0);
  const [footerVisible, setFooterVisible] = useState(false);

  const returnTo = `${location.pathname}${location.search}`;
  const signInHref = `/login?returnTo=${encodeURIComponent(returnTo)}`;
  const isSeller = Boolean(user && user.id === detail.seller.id);

  useEffect(() => {
    const next = fromDetail(detail);
    setState((current) =>
      // An event or a bid response can be newer than a snapshot fetched in flight; never roll the
      // panel back to an older bid count or a pre-close status for the same auction.
      next.bidCount < current.bidCount
        ? {
            ...next,
            currentHighBid: current.currentHighBid,
            bidCount: current.bidCount,
            minimumNextBid: current.minimumNextBid,
            auctionStatus: current.auctionStatus,
            listingStatus: current.listingStatus,
            buyNowPrice: current.buyNowPrice,
          }
        : next,
    );
    setEnded((previous) => previous || (detail.timeRemainingSeconds ?? 0) <= 0);
  }, [detail]);

  useEffect(() => {
    if (retrySeconds <= 0) {
      return undefined;
    }
    const timer = setTimeout(() => setRetrySeconds((value) => Math.max(0, value - 1)), 1000);
    return () => clearTimeout(timer);
  }, [retrySeconds]);

  const announce = useCallback((message: string) => {
    setAnnouncement(message);
  }, []);

  useEffect(() => {
    // The mobile action bar is fixed above the safe area; hide it while the page footer is on
    // screen so it never covers the footer (responsive-design.md §8).
    if (typeof IntersectionObserver === 'undefined') {
      return undefined;
    }
    const footer = document.querySelector('footer');
    if (!footer) {
      return undefined;
    }
    const observer = new IntersectionObserver((entries) => {
      setFooterVisible(entries.some((entry) => entry.isIntersecting));
    });
    observer.observe(footer);
    return () => observer.disconnect();
  }, []);

  const applyBid = useCallback(
    (currentHighBid: Money, bidCount: number, nextMinimum: Money | null, announceBid: boolean) => {
      setState((current) => ({
        ...current,
        currentHighBid,
        bidCount,
        minimumNextBid: nextMinimum,
      }));
      if (announceBid) {
        const key = `${bidCount}:${currentHighBid.amountMinor}`;
        if (lastAnnouncedBidRef.current !== key) {
          lastAnnouncedBidRef.current = key;
          announce(`New bid ${formatMoneyMinor(currentHighBid.amountMinor)}`);
        }
      }
    },
    [announce],
  );

  const handleState = useCallback((event: AuctionStateEvent) => {
    setState({
      currentHighBid: event.currentHighBid,
      bidCount: event.bidCount,
      minimumNextBid: event.minimumNextBid,
      auctionStatus: event.auctionStatus,
      listingStatus: event.listingStatus,
      reserveMet: event.reserveMet,
      endsAt: event.endsAt,
      timeRemainingSeconds: event.timeRemainingSeconds,
      buyNowPrice: event.buyNowPrice,
      startPrice: event.startPrice,
      minimumIncrement: event.minimumIncrement,
    });
    lastAnnouncedBidRef.current = `${event.bidCount}:${event.currentHighBid?.amountMinor ?? 0}`;
  }, []);

  const handleBid = useCallback(
    (event: BidEvent) => {
      applyBid(event.currentHighBid, event.bidCount, event.minimumNextBid, true);
      onBidRecorded?.();
      onRefresh?.();
    },
    [applyBid, onBidRecorded, onRefresh],
  );

  const handleClosed = useCallback(
    (event: ClosedEvent) => {
      setState((current) => ({
        ...current,
        auctionStatus: event.auctionStatus,
        listingStatus: event.listingStatus,
        currentHighBid: event.finalPrice ?? current.currentHighBid,
      }));
      setEnded(true);
      announce('This auction has ended.');
      onRefresh?.();
    },
    [announce, onRefresh],
  );

  const { status: liveStatus } = useListingEvents(detail.id, {
    onState: handleState,
    onBid: handleBid,
    onClosed: handleClosed,
    onPoll: onRefresh,
  });

  const auctionClosed = ended || state.auctionStatus !== 'OPEN' || state.listingStatus !== 'ACTIVE';
  const buyNowAvailable = !auctionClosed && state.buyNowPrice !== null;
  const disabledReason = !isAuthenticated
    ? 'Sign in to bid'
    : isSeller
      ? 'You cannot bid on your own listing'
      : auctionClosed
        ? 'This auction has ended.'
        : null;
  const actionDisabled = disabledReason !== null || submitting || retrySeconds > 0;

  async function submitBid() {
    const amountMinor = parseAmountMinor(amount);
    if (amountMinor === null || amountMinor < 1) {
      setFieldError('Enter a bid amount such as 12,50.');
      setPanelError(null);
      amountRef.current?.focus();
      return;
    }
    setSubmitting(true);
    setFieldError(null);
    setPanelError(null);
    try {
      const result = await biddingApi.placeBid(detail.id, amountMinor);
      setState((current) => ({
        ...current,
        currentHighBid: result.currentHighBid,
        bidCount: result.bidCount,
        minimumNextBid: result.minimumNextBid,
      }));
      lastAnnouncedBidRef.current = `${result.bidCount}:${result.currentHighBid.amountMinor}`;
      setAmount('');
      announce('Bid accepted');
      onBidRecorded?.();
      onRefresh?.();
      amountRef.current?.focus();
    } catch (reason: unknown) {
      if (isApiError(reason) && BID_ERROR_CODES.has(reason.code)) {
        setFieldError(reason.message);
        const minimum = reason.meta?.minimumAcceptableAmountMinor;
        const currentHigh = reason.meta?.currentHighAmountMinor;
        if (typeof minimum === 'number') {
          setState((current) => ({ ...current, minimumNextBid: money(minimum) }));
        }
        if (typeof currentHigh === 'number') {
          setState((current) => ({ ...current, currentHighBid: money(currentHigh) }));
        }
        announce(reason.message);
      } else {
        const wait = retryDelayFor(reason);
        if (wait > 0) {
          setRetrySeconds(wait);
          setPanelError({
            message: `Too many requests. Try again in ${formatWait(wait)}.`,
            signIn: false,
          });
        } else if (isApiError(reason) && reason.status === 401) {
          setPanelError({ message: 'Sign in to continue.', signIn: true });
        } else {
          setPanelError({
            message: isApiError(reason) ? reason.message : 'The bid could not be placed. Try again.',
            signIn: false,
          });
        }
      }
      onRefresh?.();
      amountRef.current?.focus();
    } finally {
      setSubmitting(false);
    }
  }

  async function confirmBuyNow() {
    setPanelError(null);
    try {
      const order = await biddingApi.buyNow(detail.id);
      navigate(`/orders/${order.id}`);
    } catch (reason: unknown) {
      const wait = retryDelayFor(reason);
      if (wait > 0) {
        setRetrySeconds(wait);
        setPanelError({ message: `Too many requests. Try again in ${formatWait(wait)}.`, signIn: false });
      } else {
        setPanelError({
          message: isApiError(reason) ? reason.message : 'Buy now is not available. Try again.',
          signIn: false,
        });
      }
      onRefresh?.();
    }
  }

  const endsAtLabel = formatEndsAt(state.endsAt);

  return (
    <section
      aria-labelledby="auction-panel-heading"
      className="rounded-md border border-border bg-surface p-4 desktop:sticky desktop:top-4"
    >
      <h2 id="auction-panel-heading" className="sr-only">
        Auction
      </h2>

      <div className="flex items-center justify-between gap-2">
        <p className="text-xs font-medium uppercase tracking-wide text-text-muted">
          {state.currentHighBid ? 'Current bid' : 'Starting price'}
        </p>
        <p className="flex items-center gap-2 text-xs font-medium text-text-muted">
          <span
            aria-hidden="true"
            className={
              liveStatus === 'live'
                ? 'inline-block h-2 w-2 rounded-pill bg-success'
                : 'inline-block h-2 w-2 rounded-pill bg-warning'
            }
          />
          {liveStatus === 'live' ? 'Live' : 'Reconnecting'}
        </p>
      </div>
      <p className="text-3xl font-semibold tabular-nums" data-testid="current-bid">
        {state.currentHighBid
          ? formatMoneyMinor(state.currentHighBid.amountMinor)
          : state.startPrice
            ? formatMoneyMinor(state.startPrice.amountMinor)
            : '—'}
      </p>

      <dl className="mt-3 grid grid-cols-2 gap-3 text-sm">
        <div>
          <dt className="font-medium">Minimum next bid</dt>
          <dd className="tabular-nums text-text-muted">
            {state.minimumNextBid ? formatMoneyMinor(state.minimumNextBid.amountMinor) : '—'}
          </dd>
        </div>
        <div>
          <dt className="font-medium">Bids</dt>
          <dd className="tabular-nums text-text-muted" data-testid="bid-count">
            {state.bidCount}
          </dd>
        </div>
        <div className="col-span-2">
          <dt className="font-medium">Ends</dt>
          <dd className="text-text-muted">
            {endsAtLabel ? <span>{endsAtLabel}</span> : '—'}
            {state.endsAt ? (
              <>
                {' · '}
                <Countdown
                  initialSeconds={state.timeRemainingSeconds}
                  onMilestone={announce}
                  onEnded={() => setEnded(true)}
                />
              </>
            ) : null}
          </dd>
        </div>
      </dl>

      {!state.reserveMet ? <p className="mt-2 text-sm font-medium text-warning">Reserve not met</p> : null}

      <p role="status" aria-live="polite" data-testid="bid-announcement" className="sr-only">
        {announcement}
      </p>

      {panelError ? (
        <Alert
          variant={panelError.signIn ? 'info' : 'danger'}
          title={panelError.signIn ? 'Sign in required' : 'Bid not accepted'}
          className="mt-3"
        >
          <p>{panelError.message}</p>
          {panelError.signIn ? (
            <AppLink to={signInHref} className="focus-ring rounded-sm font-medium text-text underline">
              Sign in
            </AppLink>
          ) : null}
        </Alert>
      ) : null}

      {disabledReason ? (
        <div className="mt-3 space-y-2">
          <p className="text-sm font-medium">
            {!isAuthenticated ? 'Sign in to bid on this auction.' : disabledReason}
          </p>
          {!isAuthenticated ? (
            <AppLink to={signInHref} className="focus-ring rounded-sm font-medium text-text underline">
              Sign in to bid
            </AppLink>
          ) : null}
        </div>
      ) : null}

      <div
        data-testid="bid-actions"
        className={cn(
          'fixed inset-x-0 bottom-0 z-10 mt-4 space-y-3 border-t border-border bg-surface-raised',
          'px-4 pb-[calc(env(safe-area-inset-bottom)+0.75rem)] pt-3 transition-transform duration-normal',
          'desktop:static desktop:z-auto desktop:mx-0 desktop:border-0 desktop:bg-transparent desktop:p-0 desktop:pt-4',
          footerVisible && 'translate-y-full desktop:translate-y-0',
        )}
      >
        <form
          className="space-y-3"
          onSubmit={(event) => {
            event.preventDefault();
            void submitBid();
          }}
        >
          <MoneyInput
            ref={amountRef}
            id={BID_FIELD_ID}
            label="Your bid"
            value={amount}
            onChange={(value) => {
              setAmount(value);
              setFieldError(null);
            }}
            help={
              state.minimumNextBid
                ? `Bid at least ${formatMoneyMinor(state.minimumNextBid.amountMinor)}.`
                : undefined
            }
            error={fieldError ?? undefined}
            disabled={disabledReason !== null}
            required
          />
          <Button
            type="submit"
            className="w-full"
            busy={submitting}
            disabled={actionDisabled}
          >
            Place bid
          </Button>
        </form>

        {buyNowAvailable && state.buyNowPrice ? (
          <BuyNowButton
            listingTitle={detail.title}
            amountMinor={state.buyNowPrice.amountMinor}
            disabled={!isAuthenticated || isSeller || retrySeconds > 0}
            onBuy={confirmBuyNow}
          />
        ) : null}
      </div>
    </section>
  );
}
