import { useEffect, useRef, useState } from 'react';
import { useLocation } from 'react-router-dom';
import { Alert } from '../../components/ui/Alert';
import { AppLink } from '../../components/ui/AppLink';
import { Button } from '../../components/ui/Button';
import { EmptyState } from '../../components/ui/EmptyState';
import { Skeleton } from '../../components/ui/Skeleton';
import { useAuth } from '../../lib/auth';
import { isApiError } from '../../lib/errors';
import { CommentComposer } from './CommentComposer';
import { CommentItem } from './CommentItem';
import { CommentModerationDialog } from './CommentModerationDialog';
import { commentsApi } from './commentsApi';
import type { CommentPage, CommentReasonCode, CommentView } from './commentTypes';

const PAGE_SIZE = 20;

/**
 * Public comment thread on a listing detail page (FR-1401..FR-1409, AC-154..AC-160, AC-196).
 */
export function CommentList({ listingId }: { listingId: string }) {
  const { isAuthenticated, hasRole } = useAuth();
  const location = useLocation();
  const isModerator = hasRole('MODERATOR') || hasRole('ADMIN');
  const returnTo = `${location.pathname}${location.search}`;

  const [page, setPage] = useState(0);
  const [data, setData] = useState<CommentPage | null>(null);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState<unknown>(null);
  const [reloadKey, setReloadKey] = useState(0);
  const [announcement, setAnnouncement] = useState('');
  const [pendingFocusId, setPendingFocusId] = useState<string | null>(null);
  const [moderationTarget, setModerationTarget] = useState<CommentView | null>(null);
  const [moderating, setModerating] = useState(false);
  const [moderationError, setModerationError] = useState<unknown>(null);
  const headingRef = useRef<HTMLHeadingElement>(null);

  useEffect(() => {
    let cancelled = false;
    setLoading(true);
    setError(null);
    commentsApi
      .list(listingId, page, PAGE_SIZE)
      .then((result) => {
        if (!cancelled) {
          setData(result);
        }
      })
      .catch((reason: unknown) => {
        if (!cancelled) {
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
  }, [listingId, page, reloadKey]);

  useEffect(() => {
    if (!pendingFocusId || !data) {
      return;
    }
    const element = document.getElementById(`comment-${pendingFocusId}`);
    if (element) {
      element.focus();
      setPendingFocusId(null);
    }
  }, [data, pendingFocusId]);

  function refreshAfterChange() {
    if (data && data.content.length === 1 && page > 0) {
      setPage((current) => current - 1);
    } else {
      setReloadKey((value) => value + 1);
    }
  }

  function handlePosted(comment: CommentView) {
    setAnnouncement('Comment posted.');
    setPendingFocusId(comment.id);
    if (page !== 0) {
      setPage(0);
    } else {
      setReloadKey((value) => value + 1);
    }
  }

  async function handleEdit(id: string, body: string, version: number) {
    await commentsApi.edit(id, body, version);
    setAnnouncement('Comment updated.');
    setReloadKey((value) => value + 1);
  }

  async function handleDelete(id: string) {
    await commentsApi.remove(id);
    setAnnouncement('Comment deleted.');
    headingRef.current?.focus();
    refreshAfterChange();
  }

  async function handleModeratedDelete(input: { reasonCode: CommentReasonCode; notes?: string }) {
    if (!moderationTarget) {
      return;
    }
    setModerating(true);
    setModerationError(null);
    try {
      await commentsApi.moderateDelete(moderationTarget.id, input);
      setModerationTarget(null);
      setAnnouncement('Comment deleted.');
      headingRef.current?.focus();
      refreshAfterChange();
    } catch (reason: unknown) {
      if (isApiError(reason) && reason.code === 'MARKETPLACE_SELF_MODERATION') {
        try {
          await commentsApi.remove(moderationTarget.id);
          setModerationTarget(null);
          setAnnouncement('Comment deleted.');
          headingRef.current?.focus();
          refreshAfterChange();
          return;
        } catch (fallbackReason: unknown) {
          setModerationError(fallbackReason);
          return;
        }
      }
      setModerationError(reason);
    } finally {
      setModerating(false);
    }
  }

  const total = data?.totalElements ?? 0;
  const notFound = isApiError(error) && error.status === 404;

  return (
    <section aria-labelledby="comments-heading" className="max-w-3xl space-y-4">
      <h2 id="comments-heading" ref={headingRef} tabIndex={-1} className="focus-ring scroll-mt-20 text-2xl">
        Comments{data ? ` (${total})` : ''}
      </h2>
      <p className="sr-only" aria-live="polite" role="status">
        {announcement}
      </p>

      {isAuthenticated ? (
        <CommentComposer listingId={listingId} onPosted={handlePosted} />
      ) : (
        <Alert variant="info" title="Sign in to comment">
          <AppLink
            to={`/login?returnTo=${encodeURIComponent(returnTo)}`}
            className="focus-ring rounded-sm font-medium text-text underline"
          >
            Sign in
          </AppLink>{' '}
          to join the conversation.
        </Alert>
      )}

      {loading && !data ? (
        <div className="space-y-3">
          <Skeleton className="h-24 w-full" label="Loading comments" />
          <Skeleton className="h-24 w-full" />
        </div>
      ) : null}

      {error ? (
        <Alert
          variant="danger"
          title={notFound ? 'Comments unavailable' : 'Could not load comments'}
          action={
            notFound ? undefined : (
              <Button variant="secondary" onClick={() => setReloadKey((value) => value + 1)}>
                Try again
              </Button>
            )
          }
        >
          {notFound
            ? 'This listing is not available for comments.'
            : isApiError(error)
              ? error.message
              : 'Try again in a moment.'}
        </Alert>
      ) : null}

      {!error && data && data.content.length === 0 ? (
        <EmptyState
          title="No comments yet"
          description="Start the conversation with a question about this item."
        />
      ) : null}

      {data && data.content.length > 0 ? (
        <ul className="list-none space-y-3 p-0">
          {data.content.map((comment) => (
            <li key={comment.id}>
              <CommentItem
                comment={comment}
                onEdit={handleEdit}
                onDelete={handleDelete}
                onModerateDelete={isModerator ? setModerationTarget : undefined}
              />
            </li>
          ))}
        </ul>
      ) : null}

      {data && data.totalPages > 1 ? (
        <nav aria-label="Comment pages" className="flex flex-wrap items-center gap-3">
          <Button
            variant="secondary"
            onClick={() => setPage((current) => Math.max(0, current - 1))}
            disabled={page === 0 || loading}
          >
            Previous
          </Button>
          <span aria-live="polite" className="text-sm text-text-muted">
            Page {page + 1} of {data.totalPages}
          </span>
          <Button
            variant="secondary"
            onClick={() => setPage((current) => current + 1)}
            disabled={page >= data.totalPages - 1 || loading}
          >
            Next
          </Button>
        </nav>
      ) : null}

      <CommentModerationDialog
        comment={moderationTarget}
        busy={moderating}
        error={moderationError}
        onCancel={() => {
          setModerationTarget(null);
          setModerationError(null);
        }}
        onConfirm={(input) => void handleModeratedDelete(input)}
      />
    </section>
  );
}
