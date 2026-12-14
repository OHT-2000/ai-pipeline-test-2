import { useState, type FormEvent } from 'react';
import { useLocation } from 'react-router-dom';
import { Alert } from '../../components/ui/Alert';
import { AppLink } from '../../components/ui/AppLink';
import { Button } from '../../components/ui/Button';
import { FormField, fieldDescriptionIds } from '../../components/ui/FormField';
import { PasswordInput } from '../../components/ui/PasswordInput';
import { authApi } from './authApi';
import { isApiError } from '../../lib/errors';
import { AuthErrorSummary } from './AuthErrorSummary';

export function ResetPasswordPage() {
  const location = useLocation();
  const token = new URLSearchParams(location.search).get('token') ?? '';
  const [password, setPassword] = useState('');
  const [confirmation, setConfirmation] = useState('');
  const [error, setError] = useState<string | null>(null);
  const [fieldErrors, setFieldErrors] = useState<Record<string, string>>({});
  const [correlationId, setCorrelationId] = useState<string | undefined>();
  const [done, setDone] = useState(false);
  const [busy, setBusy] = useState(false);

  async function submit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    setError(null);
    setFieldErrors({});
    const next: Record<string, string> = {};
    if (!token) {
      setError('This reset link is incomplete. Request a new one.');
      return;
    }
    if (!password) {
      next.password = 'Choose a new password.';
    }
    if (password !== confirmation) {
      next.confirmation = 'The passwords do not match.';
    }
    if (Object.keys(next).length > 0) {
      setFieldErrors(next);
      setError('Check the highlighted fields and try again.');
      return;
    }
    setBusy(true);
    try {
      await authApi.confirmPasswordReset(token, password);
      setDone(true);
    } catch (caught) {
      const fieldErrors = isApiError(caught)
        ? Object.fromEntries(
            caught.violations
              .filter((violation) => violation.field === 'newPassword' || violation.field === 'password')
              .map((violation) => ['password', violation.message]),
          )
        : {};
      setFieldErrors(fieldErrors);
      setError(isApiError(caught) ? caught.message : 'The password could not be changed. Try again.');
      setCorrelationId(isApiError(caught) ? caught.correlationId : undefined);
    } finally {
      setBusy(false);
    }
  }

  if (done) {
    return (
      <div className="mx-auto flex max-w-[420px] flex-col gap-6">
        <h1 className="text-3xl">Password changed</h1>
        <Alert variant="success" title="Your password was updated">
          Sign in with your new password.
        </Alert>
        <AppLink to="/login">Back to log in</AppLink>
      </div>
    );
  }

  return (
    <div className="mx-auto flex max-w-[420px] flex-col gap-6">
      <h1 className="text-3xl">Choose a new password</h1>
      {!token ? (
        <Alert variant="warning" title="Reset link incomplete">
          Open the link from your reset email again, or request a new one.
        </Alert>
      ) : null}
      {error || Object.keys(fieldErrors).length > 0 ? (
        <AuthErrorSummary
          title="Could not change password"
          message={error ?? 'Check the highlighted fields and try again.'}
          correlationId={correlationId}
          items={Object.entries(fieldErrors).map(([field, message]) => ({
            fieldId: field === 'confirmation' ? 'reset-confirmation' : 'reset-password',
            message,
          }))}
        />
      ) : null}
      <form className="flex flex-col gap-4" onSubmit={submit} noValidate>
        <FormField
          id="reset-password"
          label="New password"
          required
          help="Use 12–128 characters with at least three of: lower case, upper case, number, symbol."
          error={fieldErrors.password}
        >
          <PasswordInput
            id="reset-password"
            name="newPassword"
            autoComplete="new-password"
            value={password}
            onChange={(event) => setPassword(event.target.value)}
            invalid={Boolean(fieldErrors.password)}
            aria-describedby={fieldDescriptionIds('reset-password', {
              help: 'Use 12–128 characters with at least three of: lower case, upper case, number, symbol.',
              error: fieldErrors.password,
            })}
          />
        </FormField>
        <FormField id="reset-confirmation" label="Confirm new password" required error={fieldErrors.confirmation}>
          <PasswordInput
            id="reset-confirmation"
            name="confirmPassword"
            autoComplete="new-password"
            value={confirmation}
            onChange={(event) => setConfirmation(event.target.value)}
            invalid={Boolean(fieldErrors.confirmation)}
            aria-describedby={fieldDescriptionIds('reset-confirmation', { error: fieldErrors.confirmation })}
          />
        </FormField>
        <Button type="submit" busy={busy}>
          Save new password
        </Button>
      </form>
      <AppLink to="/forgot-password">Request a new link</AppLink>
    </div>
  );
}
