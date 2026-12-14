import { isApiError } from './errors';

export const LOCKOUT_SECONDS = 15 * 60;

export function retryDelayFor(error: unknown): number {
  if (!isApiError(error)) {
    return 0;
  }
  if (error.status === 423) {
    return LOCKOUT_SECONDS;
  }
  if (error.status === 429) {
    return error.retryAfterSeconds ?? 30;
  }
  return 0;
}

export function formatWait(seconds: number): string {
  if (seconds >= 60) {
    const minutes = Math.ceil(seconds / 60);
    return `${minutes} minute${minutes === 1 ? '' : 's'}`;
  }
  return `${seconds} second${seconds === 1 ? '' : 's'}`;
}
