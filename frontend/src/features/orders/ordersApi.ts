import { apiClient } from '../../lib/apiClient';
import type { OrderPage, OrderRole, OrderStatus, OrderView, RatingResponse } from './orderTypes';

function idempotencyKey(): string {
  if (typeof crypto !== 'undefined' && typeof crypto.randomUUID === 'function') {
    return crypto.randomUUID();
  }
  return `${Date.now()}-${Math.random().toString(16).slice(2)}`;
}

export const ordersApi = {
  create(listingId: string): Promise<OrderView> {
    return apiClient.post<OrderView>(
      '/orders',
      { listingId },
      { headers: { 'Idempotency-Key': idempotencyKey() } },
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
      { headers: { 'Idempotency-Key': idempotencyKey() } },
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
