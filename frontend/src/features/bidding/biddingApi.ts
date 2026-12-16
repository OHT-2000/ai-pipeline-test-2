import { apiClient } from '../../lib/apiClient';
import type { OrderView } from '../orders/orderTypes';
import type { BidPage, PlaceBidResponse } from './biddingTypes';

export function newIdempotencyKey(): string {
  if (typeof crypto !== 'undefined' && typeof crypto.randomUUID === 'function') {
    return crypto.randomUUID();
  }
  return 'xxxxxxxx-xxxx-4xxx-yxxx-xxxxxxxxxxxx'.replace(/[xy]/g, (char) => {
    const value = Math.floor(Math.random() * 16);
    return (char === 'x' ? value : (value & 0x3) | 0x8).toString(16);
  });
}

export const biddingApi = {
  placeBid(listingId: string, amountMinor: number): Promise<PlaceBidResponse> {
    return apiClient.post<PlaceBidResponse>(
      `/listings/${encodeURIComponent(listingId)}/bids`,
      { amount: { amountMinor, currency: 'EUR' } },
      { headers: { 'Idempotency-Key': newIdempotencyKey() } },
    );
  },

  buyNow(listingId: string): Promise<OrderView> {
    return apiClient.post<OrderView>(
      `/listings/${encodeURIComponent(listingId)}/buy-now`,
      {},
      { headers: { 'Idempotency-Key': newIdempotencyKey() } },
    );
  },

  bids(listingId: string, page = 0, size = 20): Promise<BidPage> {
    const params = new URLSearchParams({ page: String(page), size: String(size) });
    return apiClient.get<BidPage>(
      `/catalog/listings/${encodeURIComponent(listingId)}/bids?${params.toString()}`,
    );
  },

  eventsUrl(listingId: string): string {
    return `/api/v1/catalog/listings/${encodeURIComponent(listingId)}/events`;
  },
};
