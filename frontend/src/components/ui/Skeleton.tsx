import { cn } from '../../lib/cn';

export interface SkeletonProps {
  className?: string;
  label?: string;
}

export function Skeleton({ className, label }: SkeletonProps) {
  return (
    <div
      aria-hidden={label ? undefined : 'true'}
      role={label ? 'status' : undefined}
      className={cn('animate-pulse rounded-md bg-surface-muted', className)}
    >
      {label ? <span className="sr-only">{label}</span> : null}
    </div>
  );
}
