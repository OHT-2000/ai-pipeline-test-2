import { useEffect, useState } from 'react';
import { useParams } from 'react-router-dom';
import { Alert } from '../../components/ui/Alert';
import { AppLink } from '../../components/ui/AppLink';
import { Button } from '../../components/ui/Button';
import { NotFoundPage } from '../../components/pages/NotFoundPage';
import { Skeleton } from '../../components/ui/Skeleton';
import { useAuth } from '../../lib/auth';
import { isApiError } from '../../lib/errors';
import { inquiriesApi } from './inquiryApi';
import type { InquiryView } from './inquiryTypes';
import { MessageBubble } from './MessageBubble';
import { MessageComposer } from './MessageComposer';

function Participant({ role, name, city }: { role: string; name: string; city: string | null }) {
  return (
    <div>
      <dt className="font-medium">{role}</dt>
      <dd>
        {name}
        {city ? <span className="block text-sm text-text-muted">{city}</span> : null}
      </dd>
    </div>
  );
}

export function InquiryThreadPage() {
  const { id } = useParams<{ id: string }>();
  const { user } = useAuth();
  const [thread, setThread] = useState<InquiryView | null>(null);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState<unknown>(null);
  const [reload, setReload] = useState(0);
  const [announcement, setAnnouncement] = useState('');
  const [closing, setClosing] = useState(false);
  const [closeError, setCloseError] = useState<unknown>(null);

  useEffect(() => {
    if (!id) {
      setLoading(false);
      return;
    }
    let cancelled = false;
    setLoading(true);
    setError(null);
    inquiriesApi
      .detail(id)
      .then((result) => {
        if (!cancelled) {
          setThread(result);
        }
      })
      .catch((reason: unknown) => {
        if (!cancelled) {
          setThread(null);
          setError(reason);
        }
      })
      .finally(() => {
        if (!cancelled) {
          setLoading(false);
        }
      });
    return () => {
      cancelled = true;
    };
  }, [id, reload]);

  if (!id || (isApiError(error) && (error.status === 404 || error.code === 'MARKETPLACE_NOT_FOUND'))) {
    return <NotFoundPage />;
  }

  if (loading) {
    return (
      <section className="space-y-4">
        <h1 className="text-3xl">Conversation</h1>
        <Skeleton className="h-8 w-1/2" label="Loading conversation" />
        <Skeleton className="h-64 w-full" label="Loading conversation" />
      </section>
    );
  }

  if (error || !thread) {
    return (
      <section className="space-y-4">
        <h1 className="text-3xl">Conversation</h1>
        <Alert
          variant="danger"
          title="Conversation unavailable"
          action={
            <Button variant="secondary" onClick={() => setReload((value) => value + 1)}>
              Try again
            </Button>
          }
        >
          {isApiError(error) ? error.message : 'This conversation could not be loaded.'}
        </Alert>
      </section>
    );
  }

  async function send(body: string) {
    if (!thread) {
      return;
    }
    try {
      const message = await inquiriesApi.send(thread.id, body);
      setThread((current) =>
        current
          ? { ...current, messages: [...current.messages, message], lastActivityAt: message.createdAt }
          : current,
      );
      setAnnouncement('Message sent.');
    } catch (reason: unknown) {
      if (isApiError(reason) && reason.code === 'MARKETPLACE_THREAD_CLOSED') {
        setThread((current) => (current ? { ...current, status: 'CLOSED', canClose: false } : current));
      }
      throw reason;
    }
  }

  async function close() {
    if (!thread) {
      return;
    }
    setClosing(true);
    setCloseError(null);
    try {
      const closed = await inquiriesApi.close(thread.id);
      setThread(closed);
      setAnnouncement('Conversation closed.');
    } catch (reason: unknown) {
      setCloseError(reason);
    } finally {
      setClosing(false);
    }
  }

  const closed = thread.status === 'CLOSED';

  return (
    <section className="space-y-6">
      <div className="flex flex-wrap items-center gap-2 text-sm">
        <AppLink to="/inquiries" className="focus-ring rounded-sm">
          Back to inquiries
        </AppLink>
        <span
          className={`rounded-full border px-3 py-1 text-xs font-semibold ${
            closed ? 'border-border text-text-muted' : 'border-success text-success'
          }`}
        >
          {closed ? 'Closed' : 'Open'}
        </span>
      </div>

      <div>
        <p className="text-sm text-text-muted">Conversation</p>
        <h1 className="text-3xl">{thread.listingTitle}</h1>
      </div>

      {closed ? (
        <Alert variant="info" title="Conversation closed">
          This conversation is closed. You can still read it.
        </Alert>
      ) : null}

      {announcement ? (
        <p role="status" aria-live="polite" className="text-sm font-medium text-success">
          {announcement}
        </p>
      ) : null}

      <div className="grid gap-6 desktop:grid-cols-[minmax(0,1fr)_20rem]">
        <div className="min-w-0 space-y-4">
          <section aria-labelledby="messages-heading" className="rounded-md border border-border bg-surface p-4">
            <h2 id="messages-heading" className="text-xl">
              Messages
            </h2>
            {thread.messages.length === 0 ? (
              <p className="mt-2 text-sm text-text-muted">
                No messages yet. Write the first message to start the conversation.
              </p>
            ) : (
              <ol aria-label="Message history" className="mt-3 space-y-3">
                {thread.messages.map((message) => (
                  <MessageBubble key={message.id} message={message} own={message.senderId === user?.id} />
                ))}
              </ol>
            )}
          </section>

          <div
            className="sticky bottom-0 z-10 -mx-4 border-t border-border bg-surface px-4 pt-3 desktop:static desktop:mx-0 desktop:border-t-0 desktop:px-0"
            style={{ paddingBottom: 'calc(0.75rem + env(safe-area-inset-bottom))' }}
          >
            <MessageComposer onSend={send} closed={closed} />
          </div>
        </div>

        <aside className="space-y-4">
          <section aria-labelledby="participants-heading" className="rounded-md border border-border bg-surface p-4">
            <h2 id="participants-heading" className="text-xl">
              People
            </h2>
            <dl className="mt-2 space-y-3 text-sm">
              <Participant role="Buyer" name={thread.buyer.displayName} city={thread.buyer.city} />
              <Participant role="Seller" name={thread.seller.displayName} city={thread.seller.city} />
            </dl>
          </section>

          {thread.canClose ? (
            <section aria-labelledby="close-heading" className="rounded-md border border-border bg-surface p-4">
              <h2 id="close-heading" className="text-xl">
                Close conversation
              </h2>
              <p className="mt-1 text-sm text-text-muted">
                Closing makes the conversation read-only for both of you.
              </p>
              <Button variant="secondary" className="mt-3" busy={closing} onClick={() => void close()}>
                Close conversation
              </Button>
              {closeError ? (
                <Alert variant="danger" title="Conversation not closed" className="mt-3">
                  {isApiError(closeError) ? closeError.message : 'Try again.'}
                </Alert>
              ) : null}
            </section>
          ) : null}
        </aside>
      </div>
    </section>
  );
}
