import { cn } from '../../lib/cn';

const ROLE_CLASSES: Record<string, string> = {
  USER: 'border-border bg-surface-muted text-text-muted',
  SELLER: 'border-info bg-info-surface text-text',
  MODERATOR: 'border-warning bg-warning-surface text-text',
  ADMIN: 'border-primary bg-surface-muted text-text',
};

export function RoleBadge({ role }: { role: string }) {
  return (
    <span
      className={cn(
        'inline-flex items-center rounded-full border px-2 py-0.5 text-xs font-semibold uppercase tracking-wide',
        ROLE_CLASSES[role] ?? ROLE_CLASSES.USER,
      )}
    >
      {role}
    </span>
  );
}

const STATUS_CLASSES: Record<string, string> = {
  ACTIVE: 'border-success bg-success-surface text-text',
  SUSPENDED: 'border-danger bg-danger-surface text-text',
  PENDING_DELETION: 'border-warning bg-warning-surface text-text',
  DELETED: 'border-border bg-surface-muted text-text-muted',
};

export function StatusBadge({ status }: { status: string }) {
  return (
    <span
      className={cn(
        'inline-flex items-center rounded-full border px-2 py-0.5 text-xs font-semibold',
        STATUS_CLASSES[status] ?? STATUS_CLASSES.DELETED,
      )}
    >
      {status.replaceAll('_', ' ')}
    </span>
  );
}
