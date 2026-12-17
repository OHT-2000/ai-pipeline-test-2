import { describe, expect, it } from 'vitest';
import { fireEvent, screen, waitFor, within } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { http, HttpResponse } from 'msw';
import { server } from '../../test/server';
import { renderApp } from '../../test/render';
import { problem, reportPage, reportSummary } from '../../test/moderationFixtures';
import type { CatalogDetail } from '../catalog/catalogTypes';
import type { CommentPage, CommentView } from './commentTypes';

const detail: CatalogDetail = {
  id: 'listing-1',
  title: 'Vintage camera',
  primaryImageUrl: null,
  saleMode: 'FIXED_PRICE',
  price: { amountMinor: 2500, currency: 'EUR' },
  currentHighBid: null,
  bidCount: 0,
  endsAt: null,
  timeRemainingSeconds: null,
  postedAt: '2026-03-10T12:00:00Z',
  rating: null,
  commentCount: 2,
  reserveMet: true,
  seller: { id: 'seller-1', displayName: 'Jane D.', city: 'Berlin', contact: null },
  category: { id: 'cat-1', slug: 'electronics', name: 'Electronics' },
  description: 'A fully working vintage camera with a leather case.',
  condition: 'GOOD',
  status: 'ACTIVE',
  images: [],
  auction: null,
  comments: [],
  canBid: false,
  canBuyNow: false,
};

const buyerSession = {
  user: { id: 'buyer-1', displayName: 'Buyer One', roles: ['USER'] as Array<'USER'> },
  accessToken: 'test-token',
};

const moderatorSession = {
  user: { id: 'mod-1', displayName: 'Mod One', roles: ['MODERATOR'] as Array<'MODERATOR'> },
  accessToken: 'test-token',
};

function comment(overrides: Partial<CommentView> = {}): CommentView {
  return {
    id: 'comment-1',
    body: 'Is this still available?',
    author: { displayName: 'Buyer One' },
    createdAt: '2026-12-17T10:00:00Z',
    editedAt: null,
    version: 0,
    canEdit: false,
    canDelete: false,
    ...overrides,
  };
}

function page(content: CommentView[], overrides: Partial<CommentPage> = {}): CommentPage {
  return {
    content,
    page: 0,
    size: 20,
    totalElements: content.length,
    totalPages: content.length > 0 ? 1 : 0,
    ...overrides,
  };
}

function rateLimited() {
  return HttpResponse.json(
    {
      status: 429,
      code: 'MARKETPLACE_RATE_LIMITED',
      detail: 'Too many comments',
      errors: [],
      instance: 'corr-1',
    },
    {
      status: 429,
      headers: { 'Content-Type': 'application/problem+json', 'Retry-After': '60' },
    },
  );
}

describe('listing comments (AC-154, AC-155, AC-156, AC-159, AC-160, AC-196)', () => {
  it('renders the public thread for anonymous visitors with counts, edited state and pagination', async () => {
    const first = comment({ id: 'c1', body: 'Is this still available?' });
    const second = comment({
      id: 'c2',
      body: 'Can you ship it?',
      editedAt: '2026-12-17T10:05:00Z',
      version: 1,
    });
    const third = comment({ id: 'c3', body: 'Third comment' });

    server.use(
      http.get('/api/v1/catalog/listings/listing-1', () => HttpResponse.json(detail)),
      http.get('/api/v1/catalog/listings/listing-1/comments', ({ request }) => {
        const pageNumber = new URL(request.url).searchParams.get('page');
        return pageNumber === '1'
          ? HttpResponse.json(page([third], { page: 1, totalElements: 3, totalPages: 2 }))
          : HttpResponse.json(page([first, second], { totalElements: 3, totalPages: 2 }));
      }),
    );
    renderApp(['/listings/listing-1']);
    const browser = userEvent.setup();

    const region = await screen.findByRole('region', { name: 'Comments (3)' });
    expect(await within(region).findByText('Is this still available?')).toBeInTheDocument();
    expect(within(region).getByText('· edited')).toBeInTheDocument();
    const time = region.querySelector('time') as HTMLTimeElement;
    expect(time).not.toBeNull();
    expect(time).toHaveAttribute('datetime', '2026-12-17T10:00:00Z');
    expect(time).toHaveAttribute('title');
    expect(within(region).getByRole('link', { name: 'Sign in' })).toHaveAttribute(
      'href',
      '/login?returnTo=%2Flistings%2Flisting-1',
    );
    expect(within(region).queryByRole('button', { name: 'Post comment' })).not.toBeInTheDocument();

    await browser.click(within(region).getByRole('button', { name: 'Next' }));
    expect(await within(region).findByText('Third comment')).toBeInTheDocument();
    expect(within(region).getByText('Page 2 of 2')).toBeInTheDocument();
  });

  it('posts a comment, announces it and refreshes the thread', async () => {
    let comments: CommentView[] = [];
    server.use(
      http.get('/api/v1/catalog/listings/listing-1', () => HttpResponse.json(detail)),
      http.get('/api/v1/catalog/listings/listing-1/comments', () => HttpResponse.json(page(comments))),
      http.post('/api/v1/listings/listing-1/comments', async ({ request }) => {
        const payload = (await request.json()) as { body: string };
        const created = comment({ id: 'new-comment', body: payload.body, canEdit: true, canDelete: true });
        comments = [created];
        return HttpResponse.json(created, { status: 201 });
      }),
    );
    renderApp(['/listings/listing-1'], { session: buyerSession });
    const browser = userEvent.setup();

    const textbox = await screen.findByRole('textbox', { name: /^Comment/ });
    fireEvent.change(textbox, { target: { value: 'a'.repeat(900) } });
    expect(screen.getByText('900/1000')).toBeInTheDocument();
    expect(screen.getByText('900 characters used. 100 characters remaining.')).toBeInTheDocument();
    fireEvent.change(textbox, { target: { value: '' } });

    await browser.type(textbox, 'Is this still available?');
    await browser.click(screen.getByRole('button', { name: 'Post comment' }));

    expect(await screen.findByText('Is this still available?')).toBeInTheDocument();
    expect(screen.getByText('Comment posted.')).toBeInTheDocument();
    expect(screen.getByRole('heading', { name: 'Comments (1)' })).toBeInTheDocument();
  });

  it('keeps the draft and shows the mapped message when the body is rejected', async () => {
    server.use(
      http.get('/api/v1/catalog/listings/listing-1', () => HttpResponse.json(detail)),
      http.get('/api/v1/catalog/listings/listing-1/comments', () => HttpResponse.json(page([]))),
      http.post('/api/v1/listings/listing-1/comments', () =>
        problem(400, 'MARKETPLACE_INVALID_MESSAGE'),
      ),
    );
    renderApp(['/listings/listing-1'], { session: buyerSession });
    const browser = userEvent.setup();

    const textbox = await screen.findByRole('textbox', { name: /^Comment/ });
    await browser.type(textbox, 'Hello <b>world</b>');
    await browser.click(screen.getByRole('button', { name: 'Post comment' }));

    expect(
      await screen.findByText('Comments and messages must be plain text within the allowed length.'),
    ).toBeInTheDocument();
    expect(textbox).toHaveValue('Hello <b>world</b>');
  });

  it('explains the rate limit and keeps the draft', async () => {
    server.use(
      http.get('/api/v1/catalog/listings/listing-1', () => HttpResponse.json(detail)),
      http.get('/api/v1/catalog/listings/listing-1/comments', () => HttpResponse.json(page([]))),
      http.post('/api/v1/listings/listing-1/comments', () => rateLimited()),
    );
    renderApp(['/listings/listing-1'], { session: buyerSession });
    const browser = userEvent.setup();

    const textbox = await screen.findByRole('textbox', { name: /^Comment/ });
    await browser.type(textbox, 'Spam');
    await browser.click(screen.getByRole('button', { name: 'Post comment' }));

    expect(await screen.findByText('Too many comments. Try again in 60 seconds.')).toBeInTheDocument();
    expect(textbox).toHaveValue('Spam');
  });

  it('edits an own comment with its version and shows the edited label', async () => {
    let payload: unknown = null;
    let comments = [comment({ canEdit: true, canDelete: true })];
    server.use(
      http.get('/api/v1/catalog/listings/listing-1', () => HttpResponse.json(detail)),
      http.get('/api/v1/catalog/listings/listing-1/comments', () => HttpResponse.json(page(comments))),
      http.patch('/api/v1/comments/comment-1', async ({ request }) => {
        payload = await request.json();
        const updated = comment({
          body: 'Edited body',
          editedAt: '2026-12-17T10:10:00Z',
          version: 1,
          canEdit: true,
          canDelete: true,
        });
        comments = [updated];
        return HttpResponse.json(updated);
      }),
    );
    renderApp(['/listings/listing-1'], { session: buyerSession });
    const browser = userEvent.setup();

    await browser.click(await screen.findByRole('button', { name: 'Edit' }));
    const textbox = screen.getByRole('textbox', { name: /^Edit comment/ });
    await browser.clear(textbox);
    await browser.type(textbox, 'Edited body');
    await browser.click(screen.getByRole('button', { name: 'Save comment' }));

    expect(await screen.findByText('Edited body')).toBeInTheDocument();
    expect(payload).toEqual({ body: 'Edited body', version: 0 });
    expect(screen.getByText('· edited')).toBeInTheDocument();
    expect(screen.getByText('Comment updated.')).toBeInTheDocument();
  });

  it('reports a stale version conflict and keeps the edit form open', async () => {
    server.use(
      http.get('/api/v1/catalog/listings/listing-1', () => HttpResponse.json(detail)),
      http.get('/api/v1/catalog/listings/listing-1/comments', () =>
        HttpResponse.json(page([comment({ canEdit: true, canDelete: true })])),
      ),
      http.patch('/api/v1/comments/comment-1', () =>
        problem(409, 'MARKETPLACE_VERSION_CONFLICT'),
      ),
    );
    renderApp(['/listings/listing-1'], { session: buyerSession });
    const browser = userEvent.setup();

    await browser.click(await screen.findByRole('button', { name: 'Edit' }));
    await browser.click(screen.getByRole('button', { name: 'Save comment' }));

    expect(
      await screen.findByText('This page was changed in another tab. Reload to see the latest version.'),
    ).toBeInTheDocument();
    expect(screen.getByRole('textbox', { name: /^Edit comment/ })).toBeInTheDocument();
  });

  it('soft-deletes an own comment and announces the empty thread', async () => {
    let comments = [comment({ canEdit: true, canDelete: true })];
    server.use(
      http.get('/api/v1/catalog/listings/listing-1', () => HttpResponse.json(detail)),
      http.get('/api/v1/catalog/listings/listing-1/comments', () => HttpResponse.json(page(comments))),
      http.delete('/api/v1/comments/comment-1', () => {
        comments = [];
        return new HttpResponse(null, { status: 204 });
      }),
    );
    renderApp(['/listings/listing-1'], { session: buyerSession });
    const browser = userEvent.setup();

    await browser.click(await screen.findByRole('button', { name: 'Delete' }));

    expect(await screen.findByText('No comments yet')).toBeInTheDocument();
    expect(screen.getByText('Comment deleted.')).toBeInTheDocument();
    expect(screen.getByRole('heading', { name: 'Comments (0)' })).toBeInTheDocument();
  });
});

describe('moderation report comment deletion (AC-197)', () => {
  it('deletes a comment from report detail with a required reason and records the success', async () => {
    let payload: unknown = null;
    let comments = [
      comment({
        id: 'comment-1',
        body: 'Abusive comment',
        canDelete: true,
        canEdit: false,
      }),
    ];
    server.use(
      http.get('/api/v1/moderation/reports', () => HttpResponse.json(reportPage([reportSummary()]))),
      http.get('/api/v1/catalog/listings/listing-1/comments', () => HttpResponse.json(page(comments))),
      http.post('/api/v1/moderation/comments/comment-1/delete', async ({ request }) => {
        payload = await request.json();
        comments = [];
        return HttpResponse.json({ commentId: 'comment-1', deletedAt: '2026-12-17T12:00:00Z' });
      }),
    );
    renderApp(['/moderation/reports/report-0001-aaaa'], { session: moderatorSession });
    const browser = userEvent.setup();

    expect(await screen.findByRole('heading', { name: 'Comments' })).toBeInTheDocument();
    expect(await screen.findByText('Abusive comment')).toBeInTheDocument();
    await browser.click(screen.getByRole('button', { name: 'Delete' }));

    const dialog = await screen.findByRole('dialog');
    expect(within(dialog).getByRole('button', { name: 'Delete comment' })).toBeDisabled();
    await browser.selectOptions(within(dialog).getByLabelText(/Reason/), 'OFFENSIVE');
    await browser.type(within(dialog).getByLabelText(/Notes/), 'Insulting');
    await browser.click(within(dialog).getByRole('button', { name: 'Delete comment' }));

    expect(
      await screen.findByText('Comment deleted and recorded in moderation history.'),
    ).toBeInTheDocument();
    expect(payload).toEqual({ reasonCode: 'OFFENSIVE', notes: 'Insulting' });
    expect(screen.queryByText('Abusive comment')).not.toBeInTheDocument();
    await waitFor(() => expect(screen.queryByRole('dialog')).not.toBeInTheDocument());
  });

  it('cancelling the moderation dialog leaves the comment unchanged', async () => {
    let posted = false;
    server.use(
      http.get('/api/v1/moderation/reports', () => HttpResponse.json(reportPage([reportSummary()]))),
      http.get('/api/v1/catalog/listings/listing-1/comments', () =>
        HttpResponse.json(page([comment({ body: 'Abusive comment', canDelete: true })])),
      ),
      http.post('/api/v1/moderation/comments/comment-1/delete', () => {
        posted = true;
        return HttpResponse.json({ commentId: 'comment-1', deletedAt: '2026-12-17T12:00:00Z' });
      }),
    );
    renderApp(['/moderation/reports/report-0001-aaaa'], { session: moderatorSession });
    const browser = userEvent.setup();

    await browser.click(await screen.findByRole('button', { name: 'Delete' }));
    const dialog = await screen.findByRole('dialog');
    await browser.click(within(dialog).getByRole('button', { name: 'Cancel' }));

    await waitFor(() => expect(screen.queryByRole('dialog')).not.toBeInTheDocument());
    expect(screen.getByText('Abusive comment')).toBeInTheDocument();
    expect(posted).toBe(false);
  });

  it('falls back to the author delete path for a moderator own old comment', async () => {
    let deleted = false;
    let comments = [comment({ body: 'My old comment', canDelete: true, canEdit: false })];
    server.use(
      http.get('/api/v1/moderation/reports', () => HttpResponse.json(reportPage([reportSummary()]))),
      http.get('/api/v1/catalog/listings/listing-1/comments', () => HttpResponse.json(page(comments))),
      http.post('/api/v1/moderation/comments/comment-1/delete', () =>
        problem(403, 'MARKETPLACE_SELF_MODERATION'),
      ),
      http.delete('/api/v1/comments/comment-1', () => {
        deleted = true;
        comments = [];
        return new HttpResponse(null, { status: 204 });
      }),
    );
    renderApp(['/moderation/reports/report-0001-aaaa'], { session: moderatorSession });
    const browser = userEvent.setup();

    await browser.click(await screen.findByRole('button', { name: 'Delete' }));
    const dialog = await screen.findByRole('dialog');
    await browser.selectOptions(within(dialog).getByLabelText(/Reason/), 'OFFENSIVE');
    await browser.click(within(dialog).getByRole('button', { name: 'Delete comment' }));

    expect(await screen.findByText('Comment deleted.')).toBeInTheDocument();
    expect(screen.queryByText('My old comment')).not.toBeInTheDocument();
    expect(deleted).toBe(true);
    await waitFor(() => expect(screen.queryByRole('dialog')).not.toBeInTheDocument());
  });
});
