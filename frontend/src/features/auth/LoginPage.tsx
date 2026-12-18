import { useEffect, useState, type FormEvent } from 'react';
import { useLocation, useNavigate } from 'react-router-dom';
import { AppLink } from '../../components/ui/AppLink';
import { Alert } from '../../components/ui/Alert';
import { Button } from '../../components/ui/Button';
import { FormField, fieldDescriptionIds } from '../../components/ui/FormField';
import { Input } from '../../components/ui/Input';
import { PasswordInput } from '../../components/ui/PasswordInput';
import { useAuth } from '../../lib/auth';
import { isApiError } from '../../lib/errors';
import { safeReturnTo } from '../../lib/returnTo';
import { formatWait, retryDelayFor } from '../../lib/retryAfter';
import { authApi } from './authApi';
import { AuthErrorSummary } from './AuthErrorSummary';

export function LoginPage() {
  const { login, signOut } = useAuth();
  const navigate = useNavigate();
  const location = useLocation();
  const returnTo = safeReturnTo(new URLSearchParams(location.search).get('returnTo'));
  const [email, setEmail] = useState('');
  const [password, setPassword] = useState('');
  const [errors, setErrors] = useState<Record<string, string>>({});
  const [formError, setFormError] = useState<string | null>(null);
  const [correlationId, setCorrelationId] = useState<string | undefined>();
  const [busy, setBusy] = useState(false);
  const [retrySeconds, setRetrySeconds] = useState(0);
  const [blockedAccount, setBlockedAccount] = useState<'SUSPENDED' | 'PENDING_DELETION' | null>(null);
  const [cancelBusy, setCancelBusy] = useState(false);
  const [cancelError, setCancelError] = useState<string | null>(null);

  useEffect(() => {
    if (retrySeconds <= 0) {
      return;
    }
    const timer = window.setInterval(() => setRetrySeconds((value) => Math.max(0, value - 1)), 1000);
    return () => window.clearInterval(timer);
  }, [retrySeconds]);

  async function submit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    const next: Record<string, string> = {};
    if (!email.trim()) {
      next.email = 'Enter your email address.';
    }
    if (!password) {
      next.password = 'Enter your password.';
    }
    setErrors(next);
    setFormError(Object.keys(next).length > 0 ? 'Check the highlighted fields and try again.' : null);
    setCorrelationId(undefined);
    if (Object.keys(next).length > 0) {
      return;
    }

    setBusy(true);
    try {
      const user = await login(email.trim(), password);
      if (user.status === 'PENDING_DELETION') {
        setBlockedAccount('PENDING_DELETION');
        return;
      }
      navigate(returnTo ?? '/', { replace: true });
    } catch (error) {
      if (isApiError(error)) {
        if (error.code === 'MARKETPLACE_ACCOUNT_SUSPENDED') {
          setBlockedAccount('SUSPENDED');
          return;
        }
        if (error.code === 'MARKETPLACE_ACCOUNT_PENDING_DELETION') {
          setBlockedAccount('PENDING_DELETION');
          return;
        }
        const fieldErrors = Object.fromEntries(
          error.violations
            .filter((violation) => violation.field === 'email' || violation.field === 'password')
            .map((violation) => [violation.field, violation.message]),
        );
        setErrors(fieldErrors);
        const delay = retryDelayFor(error);
        const wait = formatWait(delay);
        setRetrySeconds(delay);
        setFormError(
          delay > 0 && !error.message.includes(`Try again in ${wait}`)
            ? `${error.message} Try again in ${wait}.`
            : error.message,
        );
        setCorrelationId(error.correlationId);
      } else {
        setFormError('Sign in failed. Try again.');
        setRetrySeconds(0);
      }
    } finally {
      setBusy(false);
    }
  }

  async function cancelDeletion() {
    setCancelError(null);
    setCancelBusy(true);
    try {
      await authApi.cancelErasure();
      setBlockedAccount(null);
      signOut('/login', {
        title: 'Deletion cancelled',
        description: 'Your account is active again. Sign in to continue.',
      });
    } catch (error) {
      setCancelError(
        isApiError(error) ? error.message : 'The deletion request could not be cancelled. Try again.',
      );
    } finally {
      setCancelBusy(false);
    }
  }

  if (blockedAccount === 'SUSPENDED') {
    return (
      <div className="mx-auto flex max-w-[420px] flex-col gap-6">
        <h1 className="text-3xl">Account suspended</h1>
        <Alert variant="danger" title="This account is suspended">
          Contact support if you believe this is a mistake. You cannot sign in until the suspension is lifted.
        </Alert>
        <AppLink to="/">Back to home</AppLink>
      </div>
    );
  }

  if (blockedAccount === 'PENDING_DELETION') {
    return (
      <div className="mx-auto flex max-w-[420px] flex-col gap-6">
        <h1 className="text-3xl">Account scheduled for deletion</h1>
        <Alert variant="warning" title="This account is pending deletion">
          Your account is in the deletion grace period. Cancel the deletion to keep your account and
          sign in normally.
        </Alert>
        {cancelError ? (
          <Alert variant="danger" title="Could not cancel deletion">
            {cancelError}
          </Alert>
        ) : null}
        <div className="flex flex-wrap items-center gap-4">
          <Button type="button" busy={cancelBusy} onClick={() => void cancelDeletion()}>
            Cancel deletion
          </Button>
          <AppLink to="/">Back to home</AppLink>
        </div>
      </div>
    );
  }

  return (
    <div className="mx-auto flex max-w-[420px] flex-col gap-6">
      <div className="flex flex-col gap-2">
        <h1 className="text-3xl">Log in</h1>
        <p className="text-base text-text">Sign in to manage your listings, orders and inquiries.</p>
      </div>
      {formError || Object.keys(errors).length > 0 ? (
        <AuthErrorSummary
          title="Could not sign in"
          message={formError ?? 'Check the highlighted fields and try again.'}
          correlationId={correlationId}
          items={Object.entries(errors).map(([field, message]) => ({ fieldId: `login-${field}`, message }))}
        />
      ) : null}
      {retrySeconds > 0 ? (
        <p role="status" className="text-sm text-text-muted">
          Try again in {formatWait(retrySeconds)}.
        </p>
      ) : null}
      <form className="flex flex-col gap-4" onSubmit={submit} noValidate>
        <FormField id="login-email" label="Email" required error={errors.email}>
          <Input
            id="login-email"
            name="email"
            type="email"
            autoComplete="email"
            value={email}
            onChange={(event) => setEmail(event.target.value)}
            invalid={Boolean(errors.email)}
            aria-describedby={fieldDescriptionIds('login-email', { error: errors.email })}
          />
        </FormField>
        <FormField id="login-password" label="Password" required error={errors.password}>
          <PasswordInput
            id="login-password"
            name="password"
            autoComplete="current-password"
            value={password}
            onChange={(event) => setPassword(event.target.value)}
            invalid={Boolean(errors.password)}
            aria-describedby={fieldDescriptionIds('login-password', { error: errors.password })}
          />
        </FormField>
        <Button type="submit" busy={busy} disabled={retrySeconds > 0}>
          Log in
        </Button>
      </form>
      <div className="flex flex-wrap justify-between gap-3 text-sm">
        <AppLink to="/forgot-password">Forgot password?</AppLink>
        <AppLink to="/register">Create an account</AppLink>
      </div>
    </div>
  );
}
