import { useEffect, useState } from 'react';
import { ConfirmDialog } from '../../components/ui/ConfirmDialog';
import { FormField } from '../../components/ui/FormField';
import { ErrorSummary } from '../../components/feedback/ErrorSummary';
import { isApiError } from '../../lib/errors';
import { REASON_OPTIONS, type ReasonCode, type ResolutionOutcome } from './moderationTypes';

export type ModerationActionKind =
  | 'HIDE_LISTING'
  | 'RESTORE_LISTING'
  | 'SUSPEND_USER'
  | 'UNSUSPEND_USER'
  | 'RESOLVE_ACTIONED'
  | 'DISMISS_REPORT';

export interface ModerationActionInput {
  reasonCode?: ReasonCode;
  notes?: string;
  outcome?: ResolutionOutcome;
}

interface ActionCopy {
  title: string;
  consequence: string;
  confirmLabel: string;
  destructive: boolean;
  needsReason: boolean;
  outcome?: ResolutionOutcome;
}

function copyFor(kind: ModerationActionKind, targetName: string): ActionCopy {
  switch (kind) {
    case 'HIDE_LISTING':
      return {
        title: 'Hide listing',
        consequence: `Hide “${targetName}” from the catalog? Bidding and buying stop and an open auction is cancelled.`,
        confirmLabel: 'Hide listing',
        destructive: true,
        needsReason: true,
      };
    case 'RESTORE_LISTING':
      return {
        title: 'Restore listing',
        consequence: `Restore “${targetName}” to the catalog? It becomes active unless it was sold or its auction window has passed.`,
        confirmLabel: 'Restore listing',
        destructive: false,
        needsReason: false,
      };
    case 'SUSPEND_USER':
      return {
        title: 'Suspend account',
        consequence: `Suspend ${targetName}? Their sessions are revoked, active listings are hidden and open auctions are cancelled.`,
        confirmLabel: 'Suspend user',
        destructive: true,
        needsReason: true,
      };
    case 'UNSUSPEND_USER':
      return {
        title: 'Unsuspend account',
        consequence: `Unsuspend ${targetName}? They can sign in again; their hidden listings stay hidden until restored.`,
        confirmLabel: 'Unsuspend user',
        destructive: false,
        needsReason: false,
      };
    case 'RESOLVE_ACTIONED':
      return {
        title: 'Resolve report as actioned',
        consequence: `Resolve the report on “${targetName}” as actioned? It leaves the open queue and cannot be reopened.`,
        confirmLabel: 'Resolve as actioned',
        destructive: false,
        needsReason: false,
        outcome: 'ACTIONED',
      };
    default:
      return {
        title: 'Dismiss report',
        consequence: `Dismiss the report on “${targetName}”? It leaves the open queue with no moderation action.`,
        confirmLabel: 'Dismiss report',
        destructive: false,
        needsReason: false,
        outcome: 'DISMISSED',
      };
  }
}

export interface ModerationActionDialogProps {
  kind: ModerationActionKind | null;
  targetName: string;
  busy: boolean;
  error: unknown;
  onCancel: () => void;
  onConfirm: (input: ModerationActionInput) => void;
}

export function ModerationActionDialog({
  kind,
  targetName,
  busy,
  error,
  onCancel,
  onConfirm,
}: ModerationActionDialogProps) {
  const [reasonCode, setReasonCode] = useState<ReasonCode | ''>('');
  const [notes, setNotes] = useState('');
  const [reasonError, setReasonError] = useState<string | null>(null);

  useEffect(() => {
    setReasonCode('');
    setNotes('');
    setReasonError(null);
  }, [kind]);

  if (!kind) {
    return null;
  }
  const copy = copyFor(kind, targetName);

  function confirm() {
    if (busy) {
      return;
    }
    if (copy.needsReason && !reasonCode) {
      setReasonError('Choose a reason for this action.');
      return;
    }
    setReasonError(null);
    onConfirm({
      reasonCode: reasonCode === '' ? undefined : reasonCode,
      notes: notes.trim() === '' ? undefined : notes.trim(),
      outcome: copy.outcome,
    });
  }

  return (
    <ConfirmDialog
      open
      onOpenChange={(open) => {
        if (!open) {
          onCancel();
        }
      }}
      title={copy.title}
      description={copy.consequence}
      confirmLabel={copy.confirmLabel}
      onConfirm={confirm}
      busy={busy}
      destructive={copy.destructive}
      preventOutsideClose
    >
      <div className="space-y-4">
        {error ? (
          <ErrorSummary
            title="The action could not be completed"
            message={isApiError(error) ? error.message : 'Something went wrong. Try again.'}
            correlationId={isApiError(error) ? error.correlationId : undefined}
          />
        ) : null}

        {copy.needsReason ? (
          <FormField id="moderation-reason" label="Reason" required error={reasonError ?? undefined}>
            <select
              id="moderation-reason"
              className="focus-ring min-h-control w-full rounded-sm border border-border-control bg-surface px-3 text-base"
              value={reasonCode}
              aria-invalid={reasonError ? true : undefined}
              aria-describedby={reasonError ? 'moderation-reason-error' : undefined}
              onChange={(event) => setReasonCode(event.target.value as ReasonCode | '')}
            >
              <option value="">Select a reason</option>
              {REASON_OPTIONS.map((option) => (
                <option key={option.value} value={option.value}>
                  {option.label}
                </option>
              ))}
            </select>
          </FormField>
        ) : null}

        <FormField id="moderation-notes" label="Notes" optional help="Shared with other moderators.">
          <textarea
            id="moderation-notes"
            className="focus-ring min-h-20 w-full rounded-sm border border-border-control bg-surface px-3 py-2 text-base"
            rows={3}
            value={notes}
            onChange={(event) => setNotes(event.target.value)}
          />
        </FormField>
      </div>
    </ConfirmDialog>
  );
}
