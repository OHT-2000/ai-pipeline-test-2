import { useState, type FormEvent } from 'react';
import { Alert } from '../../components/ui/Alert';
import { AppLink } from '../../components/ui/AppLink';
import { Button } from '../../components/ui/Button';
import { FormField } from '../../components/ui/FormField';
import { Input } from '../../components/ui/Input';
import { authApi } from './authApi';
import { isApiError } from '../../lib/errors';
import { AuthErrorSummary } from './AuthErrorSummary';

export function ForgotPasswordPage() {
  const [email, setEmail] = useState('');
  const [error, setError] = useState<string | null>(null);
  const [correlationId, setCorrelationId] = useState<string | undefined>();
  const [sent, setSent] = useState(false);
  const [busy, setBusy] = useState(false);

  async function submit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    setError(null);
    if (!email.trim()) {
      setError('Enter your email address.');
      return;
    }
    setBusy(true);
    try {
      await authApi.requestPasswordReset(email.trim());
      setSent(true);
    } catch (caught) {
      setError(isApiError(caught) ? caught.message : 'The request could not be sent. Try again.');
      setCorrelationId(isApiError(caught) ? caught.correlationId : undefined);
    } finally {
      setBusy(false);
    }
  }

  return (
    <div className="mx-auto flex max-w-[420px] flex-col gap-6">
      <h1 className="text-3xl">Reset your password</h1>
      {sent ? (
        <Alert variant="success" title="Check your email">
          If an account uses that email, a reset link is on its way.
        </Alert>
      ) : (
        <Alert variant="info" title="We will email a reset link">
          Enter the email for your account. The response is the same whether or not the account
          exists.
        </Alert>
      )}
      {error ? (
        <AuthErrorSummary title="Could not send the request" message={error} correlationId={correlationId} />
      ) : null}
      <form className="flex flex-col gap-4" onSubmit={submit} noValidate>
        <FormField id="forgot-email" label="Email" required help="We will send a reset link to this address.">
          <Input
            id="forgot-email"
            name="email"
            type="email"
            autoComplete="email"
            value={email}
            onChange={(event) => setEmail(event.target.value)}
            aria-describedby="forgot-email-help"
          />
        </FormField>
        <Button type="submit" busy={busy}>
          Send reset link
        </Button>
      </form>
      <AppLink to="/login">Back to log in</AppLink>
    </div>
  );
}
