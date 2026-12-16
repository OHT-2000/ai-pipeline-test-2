import { afterEach, describe, expect, it, vi } from 'vitest';
import { act, renderHook } from '@testing-library/react';
import { useListingEvents, type EventSourceLike } from './useListingEvents';

class FakeEventSource implements EventSourceLike {
  static instances: FakeEventSource[] = [];

  readonly url: string;
  onopen: ((event: Event) => void) | null = null;
  onerror: ((event: Event) => void) | null = null;
  closed = false;
  private listeners = new Map<string, Array<(event: MessageEvent<string>) => void>>();

  constructor(url: string) {
    this.url = url;
    FakeEventSource.instances.push(this);
  }

  addEventListener(type: string, listener: (event: MessageEvent<string>) => void): void {
    const current = this.listeners.get(type) ?? [];
    current.push(listener);
    this.listeners.set(type, current);
  }

  close(): void {
    this.closed = true;
  }

  open(): void {
    this.onopen?.(new Event('open'));
  }

  fail(): void {
    this.onerror?.(new Event('error'));
  }

  emit(type: string, data: unknown, id = ''): void {
    const event = { data: JSON.stringify(data), lastEventId: id } as MessageEvent<string>;
    for (const listener of this.listeners.get(type) ?? []) {
      listener(event);
    }
  }
}

const auctionState = {
  listingId: 'listing-1',
  auctionStatus: 'OPEN',
  listingStatus: 'ACTIVE',
  startPrice: { amountMinor: 1000, currency: 'EUR' },
  buyNowPrice: null,
  minimumIncrement: { amountMinor: 100, currency: 'EUR' },
  currentHighBid: { amountMinor: 1500, currency: 'EUR' },
  minimumNextBid: { amountMinor: 1600, currency: 'EUR' },
  bidCount: 2,
  reserveMet: true,
  endsAt: '2030-01-01T12:00:00Z',
  timeRemainingSeconds: 3600,
};

const bidEvent = {
  listingId: 'listing-1',
  currentHighBid: { amountMinor: 1700, currency: 'EUR' },
  bidCount: 3,
  minimumNextBid: { amountMinor: 1800, currency: 'EUR' },
  bidderDisplayName: 'J***e',
  placedAt: '2026-12-15T11:00:00Z',
};

const closedEvent = {
  listingId: 'listing-1',
  auctionStatus: 'CLOSED_SOLD',
  listingStatus: 'SOLD',
  finalPrice: { amountMinor: 1700, currency: 'EUR' },
};

function factory(): (url: string) => EventSourceLike {
  return (url: string) => new FakeEventSource(url);
}

afterEach(() => {
  FakeEventSource.instances = [];
  vi.useRealTimers();
});

describe('useListingEvents (AC-083)', () => {
  it('opens the listing stream and reports the live state', () => {
    const onState = vi.fn();
    const { result } = renderHook(() =>
      useListingEvents('listing-1', { onState }, { eventSourceFactory: factory() }),
    );

    expect(FakeEventSource.instances).toHaveLength(1);
    expect(FakeEventSource.instances[0]?.url).toBe('/api/v1/catalog/listings/listing-1/events');
    expect(result.current.status).toBe('connecting');

    act(() => FakeEventSource.instances[0]?.open());
    expect(result.current.status).toBe('live');
    expect(result.current.transport).toBe('sse');

    act(() => FakeEventSource.instances[0]?.emit('state', auctionState, '1'));
    expect(onState).toHaveBeenCalledWith(expect.objectContaining({ bidCount: 2 }));
  });

  it('delivers bid and closed events and never duplicates an event id', () => {
    const onBid = vi.fn();
    const onClosed = vi.fn();
    renderHook(() =>
      useListingEvents('listing-1', { onBid, onClosed }, { eventSourceFactory: factory() }),
    );
    const source = FakeEventSource.instances[0]!;

    act(() => {
      source.open();
      source.emit('bid', bidEvent, '2');
      source.emit('bid', bidEvent, '2');
      source.emit('closed', closedEvent, '3');
    });

    expect(onBid).toHaveBeenCalledTimes(1);
    expect(onBid).toHaveBeenCalledWith(expect.objectContaining({ bidCount: 3 }));
    expect(onClosed).toHaveBeenCalledTimes(1);
    expect(onClosed.mock.calls[0]?.[0]).toMatchObject({ auctionStatus: 'CLOSED_SOLD' });
  });

  it('falls back to polling every 15 seconds when the stream errors and reconnects', async () => {
    vi.useFakeTimers();
    const onPoll = vi.fn();
    const { result } = renderHook(() =>
      useListingEvents('listing-1', { onPoll }, { eventSourceFactory: factory(), reconnectDelayMs: 5000 }),
    );
    const first = FakeEventSource.instances[0]!;

    act(() => first.open());
    expect(result.current.status).toBe('live');

    act(() => first.fail());
    expect(result.current.status).toBe('reconnecting');
    expect(result.current.transport).toBe('polling');
    expect(first.closed).toBe(true);

    act(() => {
      vi.advanceTimersByTime(15_000);
    });
    expect(onPoll).toHaveBeenCalledTimes(1);

    act(() => {
      vi.advanceTimersByTime(5_000);
    });
    expect(FakeEventSource.instances).toHaveLength(2);
    act(() => FakeEventSource.instances[1]?.open());
    expect(result.current.status).toBe('live');
  });

  it('polls when the browser has no EventSource support', () => {
    vi.useFakeTimers();
    const onPoll = vi.fn();
    const { result } = renderHook(() =>
      useListingEvents('listing-1', { onPoll }, { pollIntervalMs: 1000 }),
    );

    expect(result.current.transport).toBe('polling');
    act(() => {
      vi.advanceTimersByTime(3000);
    });
    expect(onPoll).toHaveBeenCalledTimes(3);
  });

  it('sends only public fields and never bidder identity', () => {
    const onBid = vi.fn();
    renderHook(() => useListingEvents('listing-1', { onBid }, { eventSourceFactory: factory() }));
    const source = FakeEventSource.instances[0]!;

    act(() => {
      source.open();
      source.emit('bid', bidEvent, '7');
    });

    const payload = onBid.mock.calls[0]?.[0] as Record<string, unknown>;
    expect(Object.keys(payload).sort()).toEqual([
      'bidCount',
      'bidderDisplayName',
      'currentHighBid',
      'listingId',
      'minimumNextBid',
      'placedAt',
    ]);
    expect(payload.bidderDisplayName).toBe('J***e');
  });

  it('closes the stream on unmount', () => {
    const { unmount } = renderHook(() =>
      useListingEvents('listing-1', {}, { eventSourceFactory: factory() }),
    );
    const source = FakeEventSource.instances[0]!;
    unmount();
    expect(source.closed).toBe(true);
  });
});
