import { useEffect, useState } from 'react';
import { Alert } from '../../components/ui/Alert';
import { Button } from '../../components/ui/Button';
import { Dialog } from '../../components/ui/Dialog';
import { FormField } from '../../components/ui/FormField';
import { isApiError } from '../../lib/errors';
import { commentExcerpt } from './commentFormat';
import { COMMENT_REASON_OPTIONS, type CommentReasonCode, type CommentView } from './commentTypes';

export interface CommentModerationDialogProps {
  comment: CommentView | null;
  busy?: boolean;
  error?: unknown;
  onCancel: () => void;
  onConfirm: (input: { reasonCode: CommentReasonCode; notes?: string }) => void;
}

/**
 * Moderator soft-delete confirmation with a required reason (RULE-1404, FR-1405).
 */
export function CommentModerationDialog({
  comment,
  busy = false,
  error,
  onCancel,
  onConfirm,
}: CommentModerationDialogProps) {
  const [reasonCode, setReasonCode] = useState<CommentReasonCode | ''>('');
  const [notes, setNotes] = useState('');
  const [localError, setLocalError] = useState('');
  const commentId = comment?.id;

  useEffect(() => {
    if (commentId) {
      setReasonCode('');
      setNotes('');
      setLocalError('');
    }
  }, [commentId]);

  if (!comment) {
    return null;
  }

  const serverError = isApiError(error)
    ? error.message
    : error
      ? 'The comment could not be deleted. Try again.'
      : null;

  function confirm() {
    if (!reasonCode) {
      setLocalError('Choose a reason for deleting this comment.');
      return;
    }
    onConfirm({ reasonCode, notes: notes.trim() || undefined });
  }

  return (
    <Dialog
      open
      onOpenChange={(open) => {
        if (!open && !busy) {
          onCancel();
        }
      }}
      title="Delete this comment?"
      description="The comment is hidden from the public thread, kept for moderation records and logged with your reason."
      size="sm"
      preventOutsideClose={busy}
      footer={
        <>
          <Button variant="secondary" onClick={onCancel} disabled={busy}>
            Cancel
          </Button>
          <Button variant="danger" busy={busy} disabled={!reasonCode} onClick={confirm}>
            Delete comment
          </Button>
        </>
      }
    >
      <div className="space-y-4">
        <blockquote className="rounded-sm border-l-4 border-border bg-surface p-3 text-sm">
          <p className="font-medium">{comment.author.displayName}</p>
          <p className="mt-1 whitespace-pre-wrap break-words text-text-muted">
            {commentExcerpt(comment.body, 180)}
          </p>
        </blockquote>

        <FormField
          id="comment-delete-reason"
          label="Reason"
          required
          error={localError || undefined}
        >
          <select
            id="comment-delete-reason"
            className="focus-ring min-h-control w-full rounded-sm border border-border-control bg-surface px-3 py-2 text-base"
            value={reasonCode}
            aria-invalid={localError ? true : undefined}
            onChange={(event) => {
              setReasonCode(event.target.value as CommentReasonCode | '');
              setLocalError('');
            }}
          >
            <option value="">Choose a reason</option>
            {COMMENT_REASON_OPTIONS.map((option) => (
              <option key={option.value} value={option.value}>
                {option.label}
              </option>
            ))}
          </select>
        </FormField>

        <FormField id="comment-delete-notes" label="Notes" optional>
          <textarea
            id="comment-delete-notes"
            className="focus-ring min-h-20 w-full rounded-sm border border-border-control bg-surface px-3 py-2 text-base"
            rows={3}
            maxLength={500}
            value={notes}
            onChange={(event) => setNotes(event.target.value)}
          />
        </FormField>

        {serverError ? (
          <Alert variant="danger" title="Could not delete the comment">
            {serverError}
          </Alert>
        ) : null}
      </div>
    </Dialog>
  );
}
