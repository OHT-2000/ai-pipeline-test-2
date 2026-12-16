import type { Money } from '../listings/listingTypes';

export interface Bid {
  id: string;
  amount: Money;
  status: 'ACTIVE' | 'OUTBID' | 'WON' | 'LOST';
  placedAt: string;
}

export interface PublicBid {
  amount: Money;
  placedAt: string;
  bidderDisplayName: string;
}

export interface BidPage {
  content: PublicBid[];
  page: number;
  size: number;
  totalElements: number;
  totalPages: number;
}

export interface PlaceBidResponse {
  bid: Bid;
  currentHighBid: Money;
  bidCount: number;
  minimumNextBid: Money;
}

/** Public state pushed on connect (FR-713). */
export interface AuctionStateEvent {
  listingId: string;
  auctionStatus: string;
  listingStatus: string;
  startPrice: Money;
  buyNowPrice: Money | null;
  minimumIncrement: Money;
  currentHighBid: Money | null;
  minimumNextBid: Money;
  bidCount: number;
  reserveMet: boolean;
  endsAt: string;
  timeRemainingSeconds: number;
}

/** `bid` event payload (contracts/api-v1.md §16). */
export interface BidEvent {
  listingId: string;
  currentHighBid: Money;
  bidCount: number;
  minimumNextBid: Money;
  bidderDisplayName: string;
  placedAt: string;
}

/** `closed` event payload (contracts/api-v1.md §16). */
export interface ClosedEvent {
  listingId: string;
  auctionStatus: string;
  listingStatus: string;
  finalPrice: Money | null;
}

export type LiveStatus = 'connecting' | 'live' | 'reconnecting';

export type LiveTransport = 'sse' | 'polling';
