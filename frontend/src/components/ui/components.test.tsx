import { useState } from 'react';
import { describe, expect, it } from 'vitest';
import { render, screen, waitFor } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { renderWithProviders } from '../../test/render';
import { Alert } from './Alert';
import { Button } from './Button';
import { ConfirmDialog } from './ConfirmDialog';
import { EmptyState } from './EmptyState';
import { FormField } from './FormField';
import { Input } from './Input';
import { PasswordInput } from './PasswordInput';
import { Skeleton } from './Skeleton';
import { useToast } from '../feedback/Toast';

describe('Button', () => {
  it('keeps its label and reports a busy state while preventing double submit', () => {
    renderWithProviders(<Button busy>Save listing</Button>);
    const button = screen.getByRole('button', { name: 'Save listing' });
    expect(button).toBeDisabled();
    expect(button).toHaveAttribute('aria-busy', 'true');
  });
});

describe('PasswordInput', () => {
  it('toggles visibility with an accessible, pressed control', async () => {
    const user = userEvent.setup();
    renderWithProviders(<PasswordInput aria-label="Password" defaultValue="secret" />);
    const input = screen.getByLabelText('Password');
    expect(input).toHaveAttribute('type', 'password');

    await user.click(screen.getByRole('button', { name: 'Show password' }));
    expect(input).toHaveAttribute('type', 'text');
    const hide = screen.getByRole('button', { name: 'Hide password' });
    expect(hide).toHaveAttribute('aria-pressed', 'true');

    await user.click(hide);
    expect(input).toHaveAttribute('type', 'password');
  });
});

describe('FormField', () => {
  it('associates the label, help and error with the input', () => {
    renderWithProviders(
      <FormField id="email" label="Email" help="Use your account email." error="Enter a valid email." required>
        <Input id="email" invalid aria-describedby="email-help email-error" />
      </FormField>,
    );
    const input = screen.getByLabelText(/email/i);
    expect(input).toHaveAttribute('aria-invalid', 'true');
    expect(input).toHaveAttribute('aria-required', 'true');
    expect(input).toHaveAttribute('aria-describedby', 'email-help email-error');
    expect(screen.getByText('Use your account email.')).toHaveAttribute('id', 'email-help');
    expect(screen.getByText('Enter a valid email.')).toHaveAttribute('id', 'email-error');
    expect(screen.getByText('(Required)')).toBeInTheDocument();
  });
});

describe('Alert, Skeleton and EmptyState', () => {
  it('uses an alert role for danger and a status role for info', () => {
    const { unmount } = render(<Alert variant="danger">Request failed</Alert>);
    expect(screen.getByRole('alert')).toHaveTextContent('Request failed');
    unmount();

    render(<Alert variant="info">Heads up</Alert>);
    expect(screen.getByRole('status')).toHaveTextContent('Heads up');
  });

  it('hides skeleton placeholders from assistive technology', () => {
    const { container } = renderWithProviders(<Skeleton className="h-4 w-32" />);
    expect(container.firstElementChild).toHaveAttribute('aria-hidden', 'true');
  });

  it('renders an empty state with one action', () => {
    renderWithProviders(
      <EmptyState title="No listings yet" description="Listings appear here." action={<Button>Be the first to sell</Button>} />,
    );
    expect(screen.getByRole('heading', { level: 2, name: 'No listings yet' })).toBeInTheDocument();
    expect(screen.getByRole('button', { name: 'Be the first to sell' })).toBeInTheDocument();
  });
});

describe('ConfirmDialog', () => {
  function Harness({ busy = false }: { busy?: boolean }) {
    const [open, setOpen] = useState(false);
    const [confirmCount, setConfirmCount] = useState(0);
    return (
      <>
        <Button onClick={() => setOpen(true)}>Archive listing</Button>
        <ConfirmDialog
          open={open}
          onOpenChange={setOpen}
          title="Archive listing"
          description="The listing is hidden from the catalog. You can restore it later."
          confirmLabel="Archive listing"
          destructive
          busy={busy}
          onConfirm={() => {
            setConfirmCount((count) => count + 1);
            setOpen(false);
          }}
        />
        <output data-testid="confirm-count">{String(confirmCount)}</output>
      </>
    );
  }

  it('focuses Cancel first, closes on Escape and restores focus to the trigger', async () => {
    const user = userEvent.setup();
    renderWithProviders(<Harness />);
    const trigger = screen.getByRole('button', { name: 'Archive listing' });
    await user.click(trigger);

    const dialog = await screen.findByRole('dialog', { name: 'Archive listing' });
    const cancel = screen.getByRole('button', { name: 'Cancel' });
    await waitFor(() => expect(cancel).toHaveFocus());
    expect(dialog).toHaveTextContent(/hidden from the catalog/i);

    await user.keyboard('{Escape}');
    await waitFor(() => expect(screen.queryByRole('dialog')).not.toBeInTheDocument());
    await waitFor(() => expect(trigger).toHaveFocus());
  });

  it('runs the confirm action', async () => {
    const user = userEvent.setup();
    renderWithProviders(<Harness />);
    await user.click(screen.getByRole('button', { name: 'Archive listing' }));
    const confirm = await screen.findByRole('button', { name: 'Archive listing' });
    await user.click(confirm);
    await waitFor(() =>
      expect(screen.getByTestId('confirm-count')).toHaveTextContent('1'),
    );
  });

  it('disables the confirm control while busy', async () => {
    const user = userEvent.setup();
    renderWithProviders(<Harness busy />);
    await user.click(screen.getByRole('button', { name: 'Archive listing' }));
    expect(await screen.findByRole('button', { name: 'Archive listing' })).toBeDisabled();
  });
});

describe('Toast', () => {
  function Harness() {
    const { showToast } = useToast();
    return (
      <Button onClick={() => showToast({ title: 'Listing published', variant: 'success' })}>
        Show toast
      </Button>
    );
  }

  it('announces a transient success and can be dismissed', async () => {
    const user = userEvent.setup();
    renderWithProviders(<Harness />);
    await user.click(screen.getByRole('button', { name: 'Show toast' }));
    expect(screen.getByText('Listing published')).toBeInTheDocument();
    await user.click(screen.getByRole('button', { name: 'Dismiss notification' }));
    expect(screen.queryByText('Listing published')).not.toBeInTheDocument();
  });
});
