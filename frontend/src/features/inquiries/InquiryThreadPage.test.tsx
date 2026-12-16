import { describe, expect, it } from 'vitest';
import { screen, within } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { http, HttpResponse } from 'msw';
import { server } from '../../test/server';
import { renderApp } from '../../test/render';
import type { InquiryMessage, InquiryView } from './inquiryTypes';

const buyerSession = {
  user: { id: 'buyer-1', displayName: 'Buyer One', roles: ['USER'] as Array<'USER' | 'SELLER'> },
  accessToken: 'test-token',
};

const sellerSession = {
  user: { id: 'seller-1', displayName: 'Jane D.', roles: ['USER', 'SELLER'] as Array<'USER' | 'SELLER'> },
  accessToken: 'test-token',
};

const thread: InquiryView = {
  id: 'thread-1',
  listingId: 'listing-1',
  listingTitle: 'Vintage camera',
  status: 'OPEN',
  lastActivityAt: '2026-12-15T13:00:00Z',
  createdAt: '2026-12-15T12:00:00Z',
  closedAt: null,
  viewerRole: 'buyer',
  canClose: false,
  buyer: { id: 'buyer-1', displayName: 'Buyer One', city: 'Berlin' },
  seller: { id: 'seller-1', displayName: 'Jane D.', city: 'Hamburg' },
  messages: [
    {
      id: 'message-1',
      senderId: 'buyer-1',
      senderDisplayName: 'Buyer One',
      body: 'Is the lens included?',
      createdAt: '2026-12-15T12:30:00Z',
    },
    {
      id: 'message-2',
      senderId: 'seller-1',
      senderDisplayName: 'Jane D.',
      body: 'Yes, it is.',
      createdAt: '2026-12-15T13:00:00Z',
    },
  ],
};

function problem(status: number, code: string) {
  return HttpResponse.json(
    { status, code, detail: 'problem', errors: [], instance: 'corr-1' },
    { status, headers: { 'Content-Type': 'application/problem+json' } },
  );
}

function routeThread(value: InquiryView = thread) {
  return http.get('/api/v1/inquiries/thread-1', () => HttpResponse.json(value));
}

describe('inquiry thread (AC-107, AC-108)', () => {
  it('renders participants, chronological messages, timestamps and the labelled composer without contact data', async () => {
    server.use(routeThread());
    renderApp(['/inquiries/thread-1'], { session: buyerSession });

    expect(await screen.findByRole('heading', { level: 1, name: 'Vintage camera' })).toBeInTheDocument();
    const people = screen.getByRole('region', { name: 'People' });
    expect(within(people).getByText('Buyer One')).toBeInTheDocument();
    expect(within(people).getByText('Jane D.')).toBeInTheDocument();
    expect(within(people).getByText('Berlin')).toBeInTheDocument();
    expect(within(people).getByText('Hamburg')).toBeInTheDocument();

    const messages = screen.getByRole('list', { name: 'Message history' }).querySelectorAll('li');
    expect(messages).toHaveLength(2);
    expect(messages[0]).toHaveTextContent('Is the lens included?');
    expect(messages[1]).toHaveTextContent('Yes, it is.');

    expect(screen.getByLabelText(/Write a message/)).toBeInTheDocument();
    expect(screen.getByText('0 / 2000')).toBeInTheDocument();
    expect(screen.getByRole('button', { name: 'Send' })).toBeDisabled();
    expect(screen.queryByRole('button', { name: 'Close conversation' })).not.toBeInTheDocument();
    expect(document.body.textContent).not.toContain('@');
  });

  it('sends one message, appends it and announces success politely', async () => {
    let posted: unknown;
    const sent: InquiryMessage = {
      id: 'message-3',
      senderId: 'buyer-1',
      senderDisplayName: 'Buyer One',
      body: 'Can I collect it?',
      createdAt: '2026-12-15T14:00:00Z',
    };
    server.use(
      routeThread(),
      http.post('/api/v1/inquiries/thread-1/messages', async ({ request }) => {
        posted = await request.json();
        return HttpResponse.json(sent, { status: 201 });
      }),
    );
    renderApp(['/inquiries/thread-1'], { session: buyerSession });
    const browser = userEvent.setup();

    await browser.type(await screen.findByLabelText(/Write a message/), 'Can I collect it?');
    expect(screen.getByText('17 / 2000')).toBeInTheDocument();
    await browser.click(screen.getByRole('button', { name: 'Send' }));

    expect(await screen.findByText('Can I collect it?')).toBeInTheDocument();
    expect(posted).toEqual({ body: 'Can I collect it?' });
    expect(screen.getByLabelText(/Write a message/)).toHaveValue('');
    const announcement = screen.getByText('Message sent.');
    expect(announcement).toHaveAttribute('aria-live', 'polite');
  });

  it('does not send when Enter is pressed inside the composer', async () => {
    let calls = 0;
    server.use(
      routeThread(),
      http.post('/api/v1/inquiries/thread-1/messages', () => {
        calls += 1;
        return HttpResponse.json({ ...thread.messages[0], id: 'message-3' }, { status: 201 });
      }),
    );
    renderApp(['/inquiries/thread-1'], { session: buyerSession });
    const browser = userEvent.setup();
    const composer = await screen.findByLabelText(/Write a message/);

    await browser.type(composer, 'Hello{Enter}');
    expect(calls).toBe(0);
    expect(composer).toHaveValue('Hello\n');
    expect(screen.queryByText('Message sent.')).not.toBeInTheDocument();
  });

  it.each([
    [400, 'MARKETPLACE_INVALID_MESSAGE', 'Comments and messages must be plain text within the allowed length.'],
    [404, 'MARKETPLACE_NOT_FOUND', 'This page or listing is not available.'],
    [429, 'MARKETPLACE_RATE_LIMITED', 'Too many requests. Try again shortly.'],
    [500, 'MARKETPLACE_INTERNAL_ERROR', 'Something went wrong on our side. Try again. If it continues, share the correlation id.'],
  ])('preserves the draft and focuses the alert on %s %s', async (status, code, copy) => {
    server.use(
      routeThread(),
      http.post('/api/v1/inquiries/thread-1/messages', () => problem(status, code)),
    );
    renderApp(['/inquiries/thread-1'], { session: buyerSession });
    const browser = userEvent.setup();
    const composer = await screen.findByLabelText(/Write a message/);

    await browser.type(composer, 'Keep this draft');
    await browser.click(screen.getByRole('button', { name: 'Send' }));

    expect(await screen.findByText('Message not sent')).toBeInTheDocument();
    expect(screen.getByText(copy)).toBeInTheDocument();
    expect(composer).toHaveValue('Keep this draft');
    expect(screen.getByRole('alert').parentElement).toHaveFocus();
  });

  it('turns a closed-thread conflict into a read-only state while keeping the draft', async () => {
    server.use(
      routeThread(),
      http.post('/api/v1/inquiries/thread-1/messages', () => problem(409, 'MARKETPLACE_THREAD_CLOSED')),
    );
    renderApp(['/inquiries/thread-1'], { session: buyerSession });
    const browser = userEvent.setup();
    const composer = await screen.findByLabelText(/Write a message/);

    await browser.type(composer, 'One more question');
    await browser.click(screen.getByRole('button', { name: 'Send' }));

    expect(await screen.findByText('Message not sent')).toBeInTheDocument();
    expect(screen.getAllByText('This conversation is closed. You can still read it.').length).toBeGreaterThan(0);
    expect(composer).toHaveValue('One more question');
    expect(composer).toBeDisabled();
    expect(screen.queryByRole('button', { name: 'Send' })).not.toBeInTheDocument();
  });

  it('lets the seller close the conversation and shows the read-only explanation', async () => {
    const sellerThread: InquiryView = { ...thread, viewerRole: 'seller', canClose: true };
    const closedThread: InquiryView = {
      ...sellerThread,
      status: 'CLOSED',
      canClose: false,
      closedAt: '2026-12-15T14:30:00Z',
    };
    server.use(
      routeThread(sellerThread),
      http.post('/api/v1/inquiries/thread-1/close', () => HttpResponse.json(closedThread)),
    );
    renderApp(['/inquiries/thread-1'], { session: sellerSession });
    const browser = userEvent.setup();

    await browser.click(await screen.findByRole('button', { name: 'Close conversation' }));

    expect(await screen.findByText('Conversation closed.')).toBeInTheDocument();
    expect(screen.getByText('This conversation is closed. You can still read it.')).toBeInTheDocument();
    expect(screen.queryByRole('button', { name: 'Close conversation' })).not.toBeInTheDocument();
    expect(screen.queryByRole('button', { name: 'Send' })).not.toBeInTheDocument();
  });

  it('shows the not-found page for a non-participant direct link', async () => {
    server.use(http.get('/api/v1/inquiries/thread-1', () => problem(404, 'MARKETPLACE_NOT_FOUND')));
    renderApp(['/inquiries/thread-1'], { session: buyerSession });

    expect(await screen.findByRole('heading', { name: 'Page not found' })).toBeInTheDocument();
  });
});
