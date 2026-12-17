import { useEffect, useState, type FormEvent } from 'react';
import { Alert } from '../../components/ui/Alert';
import { Button } from '../../components/ui/Button';
import { FormField } from '../../components/ui/FormField';
import { isApiError } from '../../lib/errors';
import { commentsApi } from './commentsApi';
import type { CommentView } from './commentTypes';

const MAX_LENGTH = 1000;
const COUNTER_THRESHOLD = 900;

function errorMessage(error: unknown): string {
  if (!isApiError(error)) {
    return 'Your comment could not be posted. Try again.';
  }
  if (error.code === 'MARKETPLACE_RATE_LIMITED') {
    return error.retryAfterSeconds
      ? `Too many comments. Try again in ${error.retryAfterSeconds} seconds.`
      : 'Too many comments. Try again later.';
  }
  return error.message;
}

export interface CommentComposerProps {
  listingId: string;
  onPosted: (comment: CommentView) => void;
}

/**
 * Authenticated comment form with a character counter and a hard 1000-character stop
 * (FR-1402, FR-1403, form standards "Comment body").
 */
export function CommentComposer({ listingId, onPosted }: CommentComposerProps) {
  const [body, setBody] = useState('');
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState<unknown>(null);
  const [countAnnouncement, setCountAnnouncement] = useState('');

  const trimmed = body.trim();
  const tooLong = body.length > MAX_LENGTH;
  const disabled = busy || trimmed.length === 0 || tooLong;
  const invalidBody = isApiError(error) && error.code === 'MARKETPLACE_INVALID_MESSAGE';
  const fieldError = invalidBody ? errorMessage(error) : undefined;

  const threshold =
    body.length >= MAX_LENGTH ? 'max' : body.length >= COUNTER_THRESHOLD ? 'warning' : 'none';

  useEffect(() => {
    if (threshold === 'max') {
      setCountAnnouncement('Character limit reached.');
    } else if (threshold === 'warning') {
      setCountAnnouncement('900 characters used. 100 characters remaining.');
    } else {
      setCountAnnouncement('');
    }
  }, [threshold]);

  async function submit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    if (disabled) {
      return;
    }
    setBusy(true);
    setError(null);
    try {
      const comment = await commentsApi.create(listingId, body);
      setBody('');
      onPosted(comment);
    } catch (reason: unknown) {
      setError(reason);
    } finally {
      setBusy(false);
    }
  }

  const describedBy = [
    'comment-body-help',
    body.length >= COUNTER_THRESHOLD ? 'comment-body-count' : null,
    fieldError ? 'comment-body-error' : null,
  ]
    .filter(Boolean)
    .join(' ');

  return (
    <form onSubmit={(event) => void submit(event)} noValidate className="space-y-3">
      <FormField
        id="comment-body"
        label="Comment"
        required
        help="Plain text, up to 1000 characters. HTML is not allowed."
        error={fieldError}
      >
        <textarea
          id="comment-body"
          className="focus-ring min-h-24 w-full rounded-sm border border-border-control bg-surface px-3 py-2 text-base"
          rows={3}
          maxLength={MAX_LENGTH}
          placeholder="Ask about this item"
          value={body}
          aria-describedby={describedBy}
          aria-invalid={fieldError ? true : undefined}
          onChange={(event) => setBody(event.target.value)}
        />
      </FormField>

      {body.length >= COUNTER_THRESHOLD ? (
        <p
          id="comment-body-count"
          className={`text-sm font-medium ${body.length >= MAX_LENGTH ? 'text-danger' : 'text-warning'}`}
        >
          {body.length}/{MAX_LENGTH}
        </p>
      ) : null}
      <p className="sr-only" aria-live="polite">
        {countAnnouncement}
      </p>

      {error && !invalidBody ? (
        <Alert variant="danger" title="Could not post the comment">
          {errorMessage(error)}
        </Alert>
      ) : null}

      <Button type="submit" busy={busy} disabled={disabled}>
        Post comment
      </Button>
    </form>
  );
}
