import { apiClient } from '../../lib/apiClient';
import type { OrderPage, OrderRole, OrderStatus, OrderView, RatingResponse } from './orderTypes';

function randomUuid(): string {
  if (typeof crypto !== 'undefined' && typeof crypto.randomUUID === 'function') {
    return crypto.randomUUID();
  }
  return 'xxxxxxxx-xxxx-4xxx-yxxx-xxxxxxxxxxxx'.replace(/[xy]/g, (char) => {
    const value = Math.floor(Math.random() * 16);
    return (char === 'x' ? value : (value & 0x3) | 0x8).toString(16);
  });
}

function idempotencyKey(scope: string): string {
  const storageKey = `marketplace:idempotency:${scope}`;
  try {
    const existing = sessionStorage.getItem(storageKey);
    if (existing) {
      return existing;
    }
    const key = randomUuid();
    sessionStorage.setItem(storageKey, key);
    return key;
  } catch {
    return randomUuid();
  }
}

export const ordersApi = {
  create(listingId: string): Promise<OrderView> {
    return apiClient.post<OrderView>(
      '/orders',
      { listingId },
      { headers: { 'Idempotency-Key': idempotencyKey(`order:${listingId}`) } },
    );
  },

  list(role: OrderRole, status: OrderStatus | '', page: number, size = 20): Promise<OrderPage> {
    const params = new URLSearchParams({ role, page: String(page), size: String(size) });
    if (status) {
      params.set('status', status);
    }
    return apiClient.get<OrderPage>(`/orders?${params.toString()}`);
  },

  detail(id: string): Promise<OrderView> {
    return apiClient.get<OrderView>(`/orders/${id}`);
  },

  pay(id: string): Promise<OrderView> {
    return apiClient.post<OrderView>(
      `/orders/${id}/payment`,
      {},
      { headers: { 'Idempotency-Key': idempotencyKey(`payment:${id}`) } },
    );
  },

  cancel(id: string): Promise<OrderView> {
    return apiClient.post<OrderView>(`/orders/${id}/cancel`, {});
  },

  confirmReceipt(id: string): Promise<OrderView> {
    return apiClient.post<OrderView>(`/orders/${id}/confirm-receipt`, {});
  },

  rate(id: string, stars: number): Promise<RatingResponse> {
    return apiClient.post<RatingResponse>(`/orders/${id}/rating`, { stars });
  },
};
