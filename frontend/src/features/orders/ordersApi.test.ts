import { beforeEach, describe, expect, it } from 'vitest';
import { http, HttpResponse } from 'msw';
import { server } from '../../test/server';
import { ordersApi } from './ordersApi';

const order = { id: 'order-1' };

function problem(status: number, code: string) {
  return HttpResponse.json(
    { status, code, detail: code, errors: [], instance: 'corr-1' },
    { status, headers: { 'Content-Type': 'application/problem+json' } },
  );
}

describe('ordersApi idempotency keys', () => {
  beforeEach(() => sessionStorage.clear());

  it('uses a new key after a completed create', async () => {
    const keys: string[] = [];
    server.use(
      http.post('/api/v1/orders', ({ request }) => {
        keys.push(request.headers.get('Idempotency-Key') ?? '');
        return HttpResponse.json(order);
      }),
    );

    await ordersApi.create('listing-1');
    await ordersApi.create('listing-1');

    expect(keys).toHaveLength(2);
    expect(keys[0]).toBeTruthy();
    expect(keys[0]).not.toBe(keys[1]);
  });

  it('reuses the key after an unknown outcome and drops it after a terminal conflict', async () => {
    const keys: string[] = [];
    const recordKey = (request: Request) => {
      keys.push(request.headers.get('Idempotency-Key') ?? '');
    };

    server.use(
      http.post('/api/v1/orders', ({ request }) => {
        recordKey(request);
        return problem(503, 'MARKETPLACE_DEPENDENCY_UNAVAILABLE');
      }),
    );
    await expect(ordersApi.create('listing-1')).rejects.toThrow();
    await expect(ordersApi.create('listing-1')).rejects.toThrow();
    expect(keys[0]).toBe(keys[1]);

    server.use(
      http.post('/api/v1/orders', ({ request }) => {
        recordKey(request);
        return problem(409, 'MARKETPLACE_ALREADY_SOLD');
      }),
    );
    await expect(ordersApi.create('listing-1')).rejects.toThrow();

    server.use(
      http.post('/api/v1/orders', ({ request }) => {
        recordKey(request);
        return HttpResponse.json(order);
      }),
    );
    await ordersApi.create('listing-1');

    expect(keys[2]).not.toBe(keys[3]);
  });
});
