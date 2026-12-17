import { useEffect, useRef, useState, type FormEvent } from 'react';
import { Alert } from '../../components/ui/Alert';
import { Button } from '../../components/ui/Button';
import { FormField } from '../../components/ui/FormField';
import { isApiError } from '../../lib/errors';
import { formatAbsoluteTime, formatRelativeTime } from './commentFormat';
import type { CommentView } from './commentTypes';

const MAX_LENGTH = 1000;

function errorMessage(error: unknown): string {
  if (isApiError(error)) {
    return error.message;
  }
  if (error && typeof error === 'object' && 'message' in error
    && typeof (error as { message: unknown }).message === 'string') {
    return (error as { message: string }).message;
  }
  return 'The comment could not be updated. Try again.';
}

export interface CommentItemProps {
  comment: CommentView;
  onEdit?: (id: string, body: string, version: number) => Promise<void>;
  onDelete?: (id: string) => Promise<void>;
  onModerateDelete?: (comment: CommentView) => void;
}

/**
 * One public comment with author, relative time, optional "edited" label and permitted actions
 * (FR-1404, FR-1409, component-library "CommentItem").
 */
export function CommentItem({ comment, onEdit, onDelete, onModerateDelete }: CommentItemProps) {
  const [editing, setEditing] = useState(false);
  const [draft, setDraft] = useState(comment.body);
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState<unknown>(null);
  const articleRef = useRef<HTMLElement>(null);
  const editRef = useRef<HTMLTextAreaElement>(null);

  useEffect(() => {
    if (editing) {
      editRef.current?.focus();
    }
  }, [editing]);

  const absolute = formatAbsoluteTime(comment.createdAt);
  const editedAbsolute = comment.editedAt ? formatAbsoluteTime(comment.editedAt) : null;

  function startEditing() {
    setDraft(comment.body);
    setError(null);
    setEditing(true);
  }

  function cancelEditing() {
    setEditing(false);
    setError(null);
    articleRef.current?.focus();
  }

  async function save(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    if (!onEdit) {
      return;
    }
    const body = draft.trim();
    if (body.length === 0 || body.length > MAX_LENGTH) {
      setError({
        message: 'Comments must be 1–1000 characters of plain text without HTML.',
      });
      return;
    }
    setBusy(true);
    setError(null);
    try {
      await onEdit(comment.id, body, comment.version);
      setEditing(false);
      articleRef.current?.focus();
    } catch (reason: unknown) {
      setError(reason);
    } finally {
      setBusy(false);
    }
  }

  async function remove() {
    if (!onDelete) {
      return;
    }
    setBusy(true);
    setError(null);
    try {
      await onDelete(comment.id);
    } catch (reason: unknown) {
      setError(reason);
    } finally {
      setBusy(false);
    }
  }

  return (
    <article
      id={`comment-${comment.id}`}
      ref={articleRef}
      tabIndex={-1}
      aria-labelledby={`comment-author-${comment.id}`}
      className="focus-ring scroll-mt-20 rounded-md border border-border bg-surface p-4"
    >
      <header className="flex flex-wrap items-baseline gap-x-2 gap-y-1">
        <h3 id={`comment-author-${comment.id}`} className="text-base font-semibold">
          {comment.author.displayName}
        </h3>
        <time
          dateTime={comment.createdAt}
          title={absolute}
          aria-label={`Posted ${absolute}`}
          className="text-sm text-text-muted"
        >
          {formatRelativeTime(comment.createdAt)}
        </time>
        {editedAbsolute ? (
          <span className="text-sm text-text-muted" title={`Edited ${editedAbsolute}`}>
            · edited
          </span>
        ) : null}
      </header>

      {editing ? (
        <form onSubmit={(event) => void save(event)} noValidate className="mt-3 space-y-3">
          <FormField id={`comment-edit-${comment.id}`} label="Edit comment" required>
            <textarea
              id={`comment-edit-${comment.id}`}
              ref={editRef}
              className="focus-ring min-h-20 w-full rounded-sm border border-border-control bg-surface px-3 py-2 text-base"
              rows={3}
              maxLength={MAX_LENGTH}
              value={draft}
              onChange={(event) => setDraft(event.target.value)}
            />
          </FormField>
          {error ? (
            <Alert variant="danger" title="Could not save the edit">
              {errorMessage(error)}
            </Alert>
          ) : null}
          <div className="flex flex-wrap gap-2">
            <Button type="submit" busy={busy}>
              Save comment
            </Button>
            <Button variant="secondary" onClick={cancelEditing} disabled={busy}>
              Cancel
            </Button>
          </div>
        </form>
      ) : (
        <>
          <p className="mt-2 whitespace-pre-wrap break-words text-text">{comment.body}</p>
          {error ? (
            <div className="mt-3">
              <Alert variant="danger" title="The comment could not be changed">
                {errorMessage(error)}
              </Alert>
            </div>
          ) : null}
          {comment.canDelete && (onDelete || onModerateDelete) ? (
            <div className="mt-3 flex flex-wrap gap-2">
              {comment.canEdit && onEdit ? (
                <Button variant="link" onClick={startEditing}>
                  Edit
                </Button>
              ) : null}
              {onModerateDelete && !comment.canEdit ? (
                <Button variant="link" onClick={() => onModerateDelete(comment)}>
                  Delete
                </Button>
              ) : onDelete ? (
                <Button variant="link" onClick={() => void remove()} busy={busy}>
                  Delete
                </Button>
              ) : null}
            </div>
          ) : null}
        </>
      )}
    </article>
  );
}
