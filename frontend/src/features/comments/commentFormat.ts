export function formatAbsoluteTime(value: string): string {
  return new Intl.DateTimeFormat('en', { dateStyle: 'medium', timeStyle: 'short' }).format(
    new Date(value),
  );
}

export function formatRelativeTime(value: string, now: number = Date.now()): string {
  const created = new Date(value).getTime();
  if (Number.isNaN(created)) {
    return 'Unknown time';
  }
  const minutes = Math.max(0, Math.round((now - created) / 60_000));
  if (minutes < 1) {
    return 'just now';
  }
  if (minutes < 60) {
    return `${minutes} min ago`;
  }
  const hours = Math.round(minutes / 60);
  if (hours < 24) {
    return `${hours} h ago`;
  }
  const days = Math.round(hours / 24);
  return `${days} d ago`;
}

export function commentExcerpt(body: string, max = 60): string {
  const cleaned = body.replace(/\s+/g, ' ').trim();
  return cleaned.length <= max ? cleaned : `${cleaned.slice(0, max - 1)}…`;
}
