import { useEffect } from 'react';
import { useLocation } from 'react-router-dom';

export function focusMainHeading(): void {
  if (typeof document === 'undefined') {
    return;
  }
  const main = document.getElementById('main');
  const heading = main?.querySelector<HTMLElement>('h1');
  if (heading) {
    heading.setAttribute('tabindex', '-1');
    heading.focus();
    return;
  }
  if (main) {
    main.setAttribute('tabindex', '-1');
    main.focus();
  }
}

export function pageTitle(heading: string | null | undefined): string {
  const text = heading?.trim();
  return text && text !== 'Marketplace' ? `${text} — Marketplace` : 'Marketplace';
}

/**
 * Focuses the page heading after a route change and mirrors the heading into the
 * document title and the polite route announcement.
 */
export function useRouteFocus(): void {
  const location = useLocation();

  useEffect(() => {
    const heading = document.querySelector<HTMLElement>('#main h1');
    const title = pageTitle(heading?.textContent);
    document.title = title;
    const announcer = document.getElementById('route-announcer');
    if (announcer) {
      announcer.textContent = heading?.textContent?.trim() ?? 'Page loaded';
    }
    focusMainHeading();
  }, [location.pathname, location.search]);
}
