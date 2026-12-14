import { afterEach, describe, expect, it, vi } from 'vitest';
import { createApiClient } from '../lib/apiClient';
import { clearDependencyFailure, getDependencyState } from '../lib/dependencyStatus';
import { ApiError } from '../lib/errors';

function jsonResponse(
  status: number,
  body: unknown,
  headers: Record<string, string> = {},
): Response {
  return new Response(JSON.stringify(body), {
    status,
    headers: { 'Content-Type': 'application/json', ...headers },
  });
}

function problemResponse(status: number, body: Record<string, unknown>): Response {
  return new Response(JSON.stringify(body), {
    status,
    headers: { 'Content-Type': 'application/problem+json' },
  });
}

afterEach(() => clearDependencyFailure());

describe('api client headers and mapping (AC-012, AC-014)', () => {
  it('sends the bearer token and a correlation id on every request', async () => {
    const sentHeaders: Array<Record<string, string>> = [];
    const fetchImpl = vi.fn(async (_input: RequestInfo | URL, init?: RequestInit) => {
      sentHeaders.push(init?.headers as Record<string, string>);
      return jsonResponse(200, { ok: true });
    });
    let sequence = 0;
    const client = createApiClient({
      fetchImpl,
      getAccessToken: () => 'token-1',
      generateCorrelationId: () => `corr-${++sequence}`,
    });

    await client.get('/probe');
    await client.get('/probe');

    expect(fetchImpl).toHaveBeenCalledTimes(2);
    expect(sentHeaders[0]?.Authorization).toBe('Bearer token-1');
    expect(sentHeaders[0]?.['X-Correlation-Id']).toBe('corr-1');
    expect(sentHeaders[1]?.['X-Correlation-Id']).toBe('corr-2');
  });

  it('maps a problem+json response into ApiError with code, message and correlation id', async () => {
    const fetchImpl = vi.fn(async () =>
      problemResponse(409, {
        code: 'MARKETPLACE_BID_TOO_LOW',
        status: 409,
        instance: 'corr-9',
        meta: { minimumAcceptableAmountMinor: 1050 },
        errors: [{ field: 'amount', message: 'Too low' }],
      }),
    );
    const client = createApiClient({ fetchImpl, getAccessToken: () => 'token-1' });

    const error = await client.get('/listings/1/bids').catch((reason: unknown) => reason);
    expect(error).toBeInstanceOf(ApiError);
    const apiError = error as ApiError;
    expect(apiError.code).toBe('MARKETPLACE_BID_TOO_LOW');
    expect(apiError.status).toBe(409);
    expect(apiError.message).toContain('10,50');
    expect(apiError.correlationId).toBe('corr-9');
    expect(apiError.violations).toEqual([{ field: 'amount', message: 'Too low' }]);
  });

  it('does not redirect or clear state for a skipAuth 401', async () => {
    const onUnauthenticated = vi.fn();
    const fetchImpl = vi.fn(async () =>
      problemResponse(401, { code: 'MARKETPLACE_INVALID_CREDENTIALS', status: 401 }),
    );
    const client = createApiClient({ fetchImpl, onUnauthenticated });

    const error = (await client
      .post('/auth/login', { email: 'a@example.test', password: 'wrong' }, { skipAuth: true })
      .catch((reason: unknown) => reason)) as ApiError;

    expect(error).toBeInstanceOf(ApiError);
    expect(error.code).toBe('MARKETPLACE_INVALID_CREDENTIALS');
    expect(onUnauthenticated).not.toHaveBeenCalled();
    expect(fetchImpl).toHaveBeenCalledTimes(1);
  });

  it('does not clear the session for a locally handled 401', async () => {
    const onUnauthenticated = vi.fn();
    const fetchImpl = vi.fn(async () =>
      problemResponse(401, { code: 'MARKETPLACE_INVALID_CREDENTIALS', status: 401 }),
    );
    const client = createApiClient({ fetchImpl, getAccessToken: () => 'token-1', onUnauthenticated });

    const error = (await client
      .request('/me/password', {
        method: 'PUT',
        body: { currentPassword: 'wrong', newPassword: 'Correct-Horse-Battery-9!' },
        retryOnUnauthorized: false,
        suppressUnauthenticated: true,
      })
      .catch((reason: unknown) => reason)) as ApiError;

    expect(error).toBeInstanceOf(ApiError);
    expect(error.code).toBe('MARKETPLACE_INVALID_CREDENTIALS');
    expect(onUnauthenticated).not.toHaveBeenCalled();
    expect(fetchImpl).toHaveBeenCalledTimes(1);
  });

  it('rejects absolute URLs before attaching a bearer token', async () => {
    const fetchImpl = vi.fn();
    const client = createApiClient({ fetchImpl, getAccessToken: () => 'secret-token' });

    await expect(client.get('https://evil.example/steal')).rejects.toMatchObject({
      code: 'MARKETPLACE_VALIDATION_FAILED',
    });
    expect(fetchImpl).not.toHaveBeenCalled();
  });

  it('returns undefined for a 204 response', async () => {
    const fetchImpl = vi.fn(async () => new Response(null, { status: 204 }));
    const client = createApiClient({ fetchImpl });
    await expect(client.post('/auth/logout')).resolves.toBeUndefined();
  });
});

describe('single-flight refresh (AC-014)', () => {
  it('refreshes once for concurrent 401s and retries each request once', async () => {
    let refreshCalls = 0;
    const fetchImpl = vi.fn(async (_input: RequestInfo | URL, init?: RequestInit) => {
      const headers = init?.headers as Record<string, string>;
      if (headers.Authorization === 'Bearer refreshed') {
        return jsonResponse(200, { ok: true });
      }
      return problemResponse(401, { code: 'MARKETPLACE_UNAUTHENTICATED', status: 401 });
    });
    const onUnauthenticated = vi.fn();
    const client = createApiClient({
      fetchImpl,
      getAccessToken: () => 'expired',
      refreshAccessToken: async () => {
        refreshCalls += 1;
        await new Promise((resolve) => setTimeout(resolve, 5));
        return 'refreshed';
      },
      onUnauthenticated,
    });

    const results = await Promise.all([client.get('/a'), client.get('/b')]);

    expect(results).toEqual([{ ok: true }, { ok: true }]);
    expect(refreshCalls).toBe(1);
    expect(fetchImpl).toHaveBeenCalledTimes(4);
    expect(onUnauthenticated).not.toHaveBeenCalled();
  });

  it('redirects once without a refresh loop when the refresh fails', async () => {
    let refreshCalls = 0;
    const fetchImpl = vi.fn(async () =>
      problemResponse(401, { code: 'MARKETPLACE_UNAUTHENTICATED', status: 401 }),
    );
    const onUnauthenticated = vi.fn();
    const client = createApiClient({
      fetchImpl,
      getAccessToken: () => 'expired',
      refreshAccessToken: async () => {
        refreshCalls += 1;
        return null;
      },
      onUnauthenticated,
    });

    await expect(client.get('/a')).rejects.toBeInstanceOf(ApiError);
    await expect(client.get('/b')).rejects.toBeInstanceOf(ApiError);

    expect(refreshCalls).toBe(1);
    expect(onUnauthenticated).toHaveBeenCalledTimes(1);
  });

  it('redirects once when the retried request is still 401', async () => {
    let refreshCalls = 0;
    const fetchImpl = vi.fn(async () =>
      problemResponse(401, { code: 'MARKETPLACE_UNAUTHENTICATED', status: 401 }),
    );
    const onUnauthenticated = vi.fn();
    const client = createApiClient({
      fetchImpl,
      getAccessToken: () => 'expired',
      refreshAccessToken: async () => {
        refreshCalls += 1;
        return 'refreshed';
      },
      onUnauthenticated,
    });

    await expect(client.get('/a')).rejects.toBeInstanceOf(ApiError);
    expect(refreshCalls).toBe(1);
    expect(onUnauthenticated).toHaveBeenCalledTimes(1);
    expect(fetchImpl).toHaveBeenCalledTimes(2);
  });

  it('maps a transport failure on the retried request', async () => {
    let calls = 0;
    const fetchImpl = vi.fn(async () => {
      calls += 1;
      if (calls === 1) {
        return problemResponse(401, { code: 'MARKETPLACE_UNAUTHENTICATED', status: 401 });
      }
      throw new TypeError('network down');
    });
    const client = createApiClient({
      fetchImpl,
      getAccessToken: () => 'expired',
      refreshAccessToken: async () => 'refreshed',
    });

    await expect(client.get('/a')).rejects.toMatchObject({
      code: 'MARKETPLACE_DEPENDENCY_UNAVAILABLE',
      status: 0,
    });
    expect(getDependencyState().visible).toBe(true);
  });

  it('uses the unknown-result copy when a write transport fails', async () => {
    const fetchImpl = vi.fn(async () => {
      throw new TypeError('network down');
    });
    const client = createApiClient({ fetchImpl });

    const error = (await client.post('/listings', {}).catch((reason: unknown) => reason)) as ApiError;
    expect(error.message).toContain('result of this request is unknown');
    expect(getDependencyState().visible).toBe(false);
  });

  it('does not refresh or redirect for a 403', async () => {
    const refreshAccessToken = vi.fn(async () => 'refreshed');
    const onUnauthenticated = vi.fn();
    const fetchImpl = vi.fn(async () =>
      problemResponse(403, { code: 'MARKETPLACE_FORBIDDEN', status: 403 }),
    );
    const client = createApiClient({
      fetchImpl,
      getAccessToken: () => 'token',
      refreshAccessToken,
      onUnauthenticated,
    });

    const error = (await client.get('/admin/users').catch((reason: unknown) => reason)) as ApiError;
    expect(error.code).toBe('MARKETPLACE_FORBIDDEN');
    expect(refreshAccessToken).not.toHaveBeenCalled();
    expect(onUnauthenticated).not.toHaveBeenCalled();
  });

  it('reports a dependency failure for a failed read but not for a write', async () => {
    const fetchImpl = vi.fn(async () =>
      problemResponse(503, { code: 'MARKETPLACE_DEPENDENCY_UNAVAILABLE', status: 503 }),
    );
    const client = createApiClient({ fetchImpl });

    await expect(client.get('/catalog')).rejects.toBeInstanceOf(ApiError);
    expect(getDependencyState().visible).toBe(true);
    clearDependencyFailure();

    await expect(client.post('/listings', {})).rejects.toBeInstanceOf(ApiError);
    expect(getDependencyState().visible).toBe(false);
  });
});
