import { http, HttpResponse } from 'msw';
import { setupServer } from 'msw/node';

export const handlers = [
  http.get('/api/v1/health', () =>
    HttpResponse.json({ status: 'UP', db: 'UP', version: '0.1.0' }),
  ),
  http.get('/api/v1/categories', () => HttpResponse.json([])),
];

export const server = setupServer(...handlers);
