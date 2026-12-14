// Control characters are rejected so a crafted return path cannot smuggle a redirect.
// eslint-disable-next-line no-control-regex
const CONTROL_CHARACTERS = /[\u0000-\u001f\u007f]/;

/**
 * Accepts only a same-origin relative path; anything else is discarded so a
 * crafted `returnTo` cannot become an open redirect.
 */
export function safeReturnTo(value: string | null | undefined): string | null {
  if (!value) {
    return null;
  }
  if (!value.startsWith('/') || value.startsWith('//')) {
    return null;
  }
  if (value.includes('\\') || CONTROL_CHARACTERS.test(value)) {
    return null;
  }
  if (/^\/[a-z][a-z0-9+.-]*:/i.test(value)) {
    return null;
  }
  return value;
}

export function currentReturnTo(location: { pathname: string; search: string }): string {
  return `${location.pathname}${location.search}`;
}

export function loginPathFor(returnTo: string): string {
  const safe = safeReturnTo(returnTo);
  return safe ? `/login?returnTo=${encodeURIComponent(safe)}` : '/login';
}
