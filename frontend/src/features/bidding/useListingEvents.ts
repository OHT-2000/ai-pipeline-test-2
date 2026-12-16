import { useEffect, useRef, useState } from 'react';
import { biddingApi } from './biddingApi';
import type {
  AuctionStateEvent,
  BidEvent,
  ClosedEvent,
  LiveStatus,
  LiveTransport,
} from './biddingTypes';

export interface EventSourceLike {
  addEventListener(type: string, listener: (event: MessageEvent<string>) => void): void;
  close(): void;
  onopen: ((event: Event) => void) | null;
  onerror: ((event: Event) => void) | null;
}

export interface ListingEventHandlers {
  onState?: (state: AuctionStateEvent) => void;
  onBid?: (event: BidEvent) => void;
  onClosed?: (event: ClosedEvent) => void;
  onPoll?: () => void;
}

export interface ListingEventsOptions {
  eventSourceFactory?: (url: string) => EventSourceLike;
  pollIntervalMs?: number;
  reconnectDelayMs?: number;
}

export interface ListingEventsResult {
  status: LiveStatus;
  transport: LiveTransport;
}

const DEFAULT_POLL_INTERVAL_MS = 15_000;
const DEFAULT_RECONNECT_DELAY_MS = 5_000;

function parse<T>(event: MessageEvent<string>): T | null {
  try {
    return JSON.parse(event.data) as T;
  } catch {
    return null;
  }
}

/**
 * Subscribes to the public listing event stream with a 15 s polling fallback (FR-713, ADR-011).
 *
 * <p>The REST detail endpoint stays authoritative: every event is a hint to refresh local state, and a
 * dropped stream switches to polling until the stream can be re-established.
 */
export function useListingEvents(
  listingId: string | null,
  handlers: ListingEventHandlers,
  options: ListingEventsOptions = {},
): ListingEventsResult {
  const handlersRef = useRef(handlers);
  handlersRef.current = handlers;
  const optionsRef = useRef(options);
  optionsRef.current = options;
  const [status, setStatus] = useState<LiveStatus>('connecting');
  const [transport, setTransport] = useState<LiveTransport>('sse');

  useEffect(() => {
    if (!listingId) {
      setStatus('connecting');
      return undefined;
    }
    const pollIntervalMs = optionsRef.current.pollIntervalMs ?? DEFAULT_POLL_INTERVAL_MS;
    const reconnectDelayMs = optionsRef.current.reconnectDelayMs ?? DEFAULT_RECONNECT_DELAY_MS;
    const factory =
      optionsRef.current.eventSourceFactory ??
      (typeof window !== 'undefined' && 'EventSource' in window
        ? (url: string) => new window.EventSource(url)
        : undefined);

    let disposed = false;
    let source: EventSourceLike | null = null;
    let pollTimer: ReturnType<typeof setInterval> | null = null;
    let reconnectTimer: ReturnType<typeof setTimeout> | null = null;
    const seenEventIds = new Set<string>();

    const poll = () => {
      if (disposed || (typeof document !== 'undefined' && document.hidden)) {
        return;
      }
      handlersRef.current.onPoll?.();
    };

    const stopPolling = () => {
      if (pollTimer !== null) {
        clearInterval(pollTimer);
        pollTimer = null;
      }
    };

    const startPolling = () => {
      if (pollTimer !== null || disposed) {
        return;
      }
      setTransport('polling');
      pollTimer = setInterval(poll, pollIntervalMs);
    };

    const handleVisibility = () => {
      if (!document.hidden && pollTimer !== null) {
        poll();
      }
    };

    const closeSource = () => {
      if (source) {
        source.close();
        source = null;
      }
    };

    const scheduleReconnect = () => {
      if (reconnectTimer !== null || disposed) {
        return;
      }
      reconnectTimer = setTimeout(() => {
        reconnectTimer = null;
        connect();
      }, reconnectDelayMs);
    };

    const isFresh = (id: string | undefined): boolean => {
      if (!id) {
        return true;
      }
      if (seenEventIds.has(id)) {
        return false;
      }
      seenEventIds.add(id);
      return true;
    };

    function connect() {
      if (disposed || !factory) {
        return;
      }
      closeSource();
      const created = factory(biddingApi.eventsUrl(listingId as string));
      source = created;
      created.onopen = () => {
        if (disposed) {
          return;
        }
        setStatus('live');
        setTransport('sse');
        stopPolling();
      };
      created.onerror = () => {
        if (disposed) {
          return;
        }
        setStatus('reconnecting');
        closeSource();
        startPolling();
        scheduleReconnect();
      };
      created.addEventListener('state', (event) => {
        if (!isFresh(event.lastEventId)) {
          return;
        }
        const payload = parse<AuctionStateEvent>(event);
        if (payload) {
          handlersRef.current.onState?.(payload);
        }
      });
      created.addEventListener('bid', (event) => {
        if (!isFresh(event.lastEventId)) {
          return;
        }
        const payload = parse<BidEvent>(event);
        if (payload) {
          handlersRef.current.onBid?.(payload);
        }
      });
      created.addEventListener('closed', (event) => {
        if (!isFresh(event.lastEventId)) {
          return;
        }
        const payload = parse<ClosedEvent>(event);
        if (payload) {
          handlersRef.current.onClosed?.(payload);
        }
      });
    }

    if (!factory) {
      setStatus('reconnecting');
      startPolling();
    } else {
      connect();
    }
    if (typeof document !== 'undefined') {
      document.addEventListener('visibilitychange', handleVisibility);
    }

    return () => {
      disposed = true;
      closeSource();
      stopPolling();
      if (reconnectTimer !== null) {
        clearTimeout(reconnectTimer);
      }
      if (typeof document !== 'undefined') {
        document.removeEventListener('visibilitychange', handleVisibility);
      }
    };
    // Handlers and options are read through refs so a parent re-render never tears down an open stream.
  }, [listingId]);

  return { status, transport };
}
