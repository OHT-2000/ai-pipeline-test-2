import { useRef, useState, type FormEvent } from 'react';
import { ErrorSummary } from '../../components/feedback/ErrorSummary';
import { Button } from '../../components/ui/Button';
import { FormField } from '../../components/ui/FormField';
import { isApiError } from '../../lib/errors';

const MAX_LENGTH = 2000;

export interface MessageComposerProps {
  onSend: (body: string) => Promise<void>;
  closed?: boolean;
}

export function MessageComposer({ onSend, closed = false }: MessageComposerProps) {
  const [draft, setDraft] = useState('');
  const [sending, setSending] = useState(false);
  const [error, setError] = useState<unknown>(null);
  const textareaRef = useRef<HTMLTextAreaElement>(null);

  async function submit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    if (sending || closed) {
      return;
    }
    const body = draft.trim();
    if (!body || body.length > MAX_LENGTH) {
      return;
    }
    setSending(true);
    setError(null);
    try {
      await onSend(body);
      setDraft('');
      textareaRef.current?.focus();
    } catch (reason: unknown) {
      setError(reason);
    } finally {
      setSending(false);
    }
  }

  const errorMessage = isApiError(error) ? error.message : 'Your message could not be sent. Try again.';

  return (
    <form onSubmit={submit} className="space-y-3" noValidate>
      <FormField
        id="message-body"
        label="Write a message"
        help="Plain text, 1–2000 characters. HTML is not allowed."
        required
      >
        <textarea
          ref={textareaRef}
          id="message-body"
          value={draft}
          rows={3}
          maxLength={MAX_LENGTH}
          disabled={closed}
          aria-describedby="message-body-help message-counter"
          aria-invalid={error ? true : undefined}
          onChange={(event) => setDraft(event.target.value)}
          className={`min-h-28 w-full rounded-sm border bg-surface px-3 py-2 text-base text-text focus-ring ${
            error ? 'border-danger' : 'border-border-control'
          } disabled:cursor-not-allowed disabled:bg-surface-muted disabled:text-text-muted`}
        />
      </FormField>
      <div className="flex flex-wrap items-center justify-between gap-2">
        <p id="message-counter" className="text-sm text-text-muted tabular-nums">
          {draft.length} / {MAX_LENGTH}
        </p>
        {closed ? null : (
          <Button type="submit" busy={sending} disabled={!draft.trim() || sending}>
            Send
          </Button>
        )}
      </div>
      {error ? (
        <ErrorSummary
          title="Message not sent"
          message={errorMessage}
          correlationId={isApiError(error) ? error.correlationId : undefined}
        />
      ) : null}
    </form>
  );
}
