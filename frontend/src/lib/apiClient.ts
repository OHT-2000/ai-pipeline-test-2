import { authStore } from './authStore';
import { reportDependencyFailure } from './dependencyStatus';
import { ApiError, problemToApiError, type ProblemDocument } from './errors';

export interface ApiClientOptions {
  baseUrl?: string;
  fetchImpl?: typeof fetch;
  getAccessToken?: () => string | null;
  refreshAccessToken?: () => Promise<string | null>;
  onUnauthenticated?: () => void;
  generateCorrelationId?: () => string;
}

export interface RequestOptions {
  method?: string;
  body?: unknown;
  headers?: Record<string, string>;
  signal?: AbortSignal;
  skipAuth?: boolean;
  retryOnUnauthorized?: boolean;
  suppressUnauthenticated?: boolean;
}

export interface ApiClient {
  request<T>(path: string, options?: RequestOptions): Promise<T>;
  get<T>(path: string, options?: Omit<RequestOptions, 'method' | 'body'>): Promise<T>;
  post<T>(path: string, body?: unknown, options?: Omit<RequestOptions, 'method' | 'body'>): Promise<T>;
  reset(): void;
}

const DEFAULT_BASE_URL = '/api/v1';

function parseRetryAfter(value: string | null): number | undefined {
  if (!value) {
    return undefined;
  }
  const seconds = Number.parseInt(value, 10);
  return Number.isFinite(seconds) && seconds >= 0 ? seconds : undefined;
}

function defaultCorrelationId(): string {
  if (typeof crypto !== 'undefined' && typeof crypto.randomUUID === 'function') {
    return `web-${crypto.randomUUID()}`;
  }
  return `web-${Date.now()}-${Math.random().toString(16).slice(2)}`;
}

function currentReturnTo(): string {
  if (typeof window === 'undefined') {
    return '/';
  }
  return `${window.location.pathname}${window.location.search}`;
}

export function createApiClient(options: ApiClientOptions = {}): ApiClient {
  const baseUrl = options.baseUrl ?? DEFAULT_BASE_URL;
  const fetchImpl: typeof fetch =
    options.fetchImpl ?? ((input, init) => globalThis.fetch(input, init));
  const getAccessToken = options.getAccessToken ?? (() => authStore.getAccessToken());
  const generateCorrelationId = options.generateCorrelationId ?? defaultCorrelationId;

  let refreshPromise: Promise<string | null> | null = null;
  let refreshFailed = false;
  let unauthenticatedReported = false;

  const defaultOnUnauthenticated = () => {
    authStore.clear();
    if (typeof window !== 'undefined') {
      const returnTo = currentReturnTo();
      const query = returnTo.startsWith('/') ? `?returnTo=${encodeURIComponent(returnTo)}` : '';
      window.location.assign(`/login${query}`);
    }
  };

  const onUnauthenticated = options.onUnauthenticated ?? defaultOnUnauthenticated;

  function handleUnauthenticated(): void {
    if (unauthenticatedReported) {
      return;
    }
    unauthenticatedReported = true;
    refreshFailed = true;
    onUnauthenticated();
  }

  async function refreshOnce(): Promise<string | null> {
    if (refreshFailed || !options.refreshAccessToken) {
      return null;
    }
    if (!refreshPromise) {
      refreshPromise = options
        .refreshAccessToken()
        .then((token) => {
          if (!token) {
            refreshFailed = true;
          }
          return token;
        })
        .catch(() => {
          refreshFailed = true;
          return null;
        })
        .finally(() => {
          refreshPromise = null;
        });
    }
    return refreshPromise;
  }

  async function parseProblem(response: Response): Promise<ApiError> {
    const correlationId = response.headers.get('X-Correlation-Id') ?? undefined;
    const retryAfterSeconds = parseRetryAfter(response.headers.get('Retry-After'));
    const contentType = response.headers.get('Content-Type') ?? '';
    if (contentType.includes('json')) {
      try {
        const problem = (await response.json()) as ProblemDocument;
        return problemToApiError(problem, response.status, correlationId, retryAfterSeconds);
      } catch {
        return new ApiError({ code: 'UNKNOWN', status: response.status, correlationId, retryAfterSeconds });
      }
    }
    return new ApiError({ code: 'UNKNOWN', status: response.status, correlationId, retryAfterSeconds });
  }

  async function execute<T>(path: string, requestOptions: RequestOptions): Promise<T> {
    if (/^(?:[a-z][a-z0-9+.-]*:)?\/\//i.test(path) || /^[a-z][a-z0-9+.-]*:/i.test(path)) {
      throw new ApiError({
        code: 'MARKETPLACE_VALIDATION_FAILED',
        status: 0,
        message: 'The API client only accepts same-origin relative paths.',
      });
    }
    const url = `${baseUrl}${path}`;
    const headers: Record<string, string> = {
      Accept: 'application/json, application/problem+json',
      'X-Correlation-Id': generateCorrelationId(),
      ...requestOptions.headers,
    };
    const token = getAccessToken();
    if (token && !requestOptions.skipAuth) {
      headers.Authorization = `Bearer ${token}`;
    }
    const init: RequestInit = {
      method: requestOptions.method ?? 'GET',
      headers,
      signal: requestOptions.signal,
    };
    if (requestOptions.body !== undefined) {
      headers['Content-Type'] = 'application/json';
      init.body = JSON.stringify(requestOptions.body);
    }

    const isRead = (requestOptions.method ?? 'GET') === 'GET';
    const dependencyMessage = isRead
      ? 'The service is temporarily unavailable. Your changes were not saved.'
      : 'The result of this request is unknown. Reload before trying again.';

    async function fetchOnce(): Promise<Response> {
      try {
        return await fetchImpl(url, init);
      } catch (error) {
        if (isRead) {
          reportDependencyFailure(
            () => execute<T>(path, requestOptions),
            headers['X-Correlation-Id'],
          );
        }
        throw new ApiError({
          code: 'MARKETPLACE_DEPENDENCY_UNAVAILABLE',
          status: 0,
          message: dependencyMessage,
          correlationId: headers['X-Correlation-Id'],
          meta: { cause: error instanceof Error ? error.message : 'network error' },
        });
      }
    }

    let response = await fetchOnce();

    if (response.status === 401 && !requestOptions.skipAuth && requestOptions.retryOnUnauthorized !== false) {
      const refreshed = await refreshOnce();
      if (!refreshed) {
        handleUnauthenticated();
        throw await parseProblem(response);
      }
      headers.Authorization = `Bearer ${refreshed}`;
      const retry = await fetchOnce();
      if (retry.status === 401) {
        handleUnauthenticated();
        throw await parseProblem(retry);
      }
      response = retry;
    } else if (response.status === 401 && !requestOptions.skipAuth
            && requestOptions.suppressUnauthenticated !== true) {
      handleUnauthenticated();
      throw await parseProblem(response);
    }

    if (!response.ok) {
      const error = await parseProblem(response);
      if (response.status === 503 && isRead) {
        reportDependencyFailure(
          () => execute<T>(path, requestOptions),
          error.correlationId ?? headers['X-Correlation-Id'],
        );
      }
      throw error;
    }

    unauthenticatedReported = false;
    if (response.status === 204) {
      return undefined as T;
    }
    const contentType = response.headers.get('Content-Type') ?? '';
    if (contentType.includes('json')) {
      return (await response.json()) as T;
    }
    return undefined as T;
  }

  return {
    request: execute,
    get<T>(path: string, requestOptions: Omit<RequestOptions, 'method' | 'body'> = {}) {
      return execute<T>(path, { ...requestOptions, method: 'GET' });
    },
    post<T>(
      path: string,
      body?: unknown,
      requestOptions: Omit<RequestOptions, 'method' | 'body'> = {},
    ) {
      return execute<T>(path, { ...requestOptions, method: 'POST', body });
    },
    reset() {
      refreshFailed = false;
      unauthenticatedReported = false;
      refreshPromise = null;
    },
  };
}

export const apiClient = createApiClient({
  refreshAccessToken: async () => {
    try {
      const result = await apiClient.post<{ accessToken: string }>('/auth/refresh', undefined, {
        skipAuth: true,
        retryOnUnauthorized: false,
      });
      const token = result?.accessToken ?? null;
      authStore.setAccessToken(token);
      return token;
    } catch {
      return null;
    }
  },
});
