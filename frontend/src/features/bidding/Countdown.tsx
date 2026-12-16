import { useEffect, useRef, useState } from 'react';

export interface CountdownProps {
  /** Server-computed remaining seconds at render time (RULE-605). */
  initialSeconds: number;
  onMilestone?: (message: string) => void;
  onEnded?: () => void;
}

export function formatRemaining(totalSeconds: number): string {
  const seconds = Math.max(0, Math.trunc(totalSeconds));
  const hours = Math.floor(seconds / 3600);
  const minutes = Math.floor((seconds % 3600) / 60);
  const rest = seconds % 60;
  if (hours > 0) {
    return `${hours} h ${String(minutes).padStart(2, '0')} min ${String(rest).padStart(2, '0')} s`;
  }
  if (minutes > 0) {
    return `${minutes} min ${String(rest).padStart(2, '0')} s`;
  }
  return `${rest} s`;
}

/**
 * Live remaining time. Per-second updates are not announced; a static end time is always rendered next to
 * it and only the 60-second and close milestones are announced (accessibility.md §6).
 */
export function Countdown({ initialSeconds, onMilestone, onEnded }: CountdownProps) {
  const [remaining, setRemaining] = useState(() => Math.max(0, Math.trunc(initialSeconds)));
  const announcedRef = useRef({ minute: initialSeconds <= 60, ended: initialSeconds <= 0 });

  useEffect(() => {
    setRemaining(Math.max(0, Math.trunc(initialSeconds)));
    announcedRef.current = { minute: initialSeconds <= 60, ended: initialSeconds <= 0 };
  }, [initialSeconds]);

  useEffect(() => {
    if (remaining <= 0) {
      if (!announcedRef.current.ended) {
        announcedRef.current.ended = true;
        onMilestone?.('This auction has ended.');
        onEnded?.();
      }
      return undefined;
    }
    const timer = setTimeout(() => setRemaining((value) => Math.max(0, value - 1)), 1000);
    return () => clearTimeout(timer);
  }, [remaining, onMilestone, onEnded]);

  useEffect(() => {
    if (remaining > 0 && remaining <= 60 && !announcedRef.current.minute) {
      announcedRef.current.minute = true;
      onMilestone?.('Ending in less than a minute.');
    }
  }, [remaining, onMilestone]);

  return (
    <span className="tabular-nums" aria-live="off">
      {formatRemaining(remaining)}
    </span>
  );
}
