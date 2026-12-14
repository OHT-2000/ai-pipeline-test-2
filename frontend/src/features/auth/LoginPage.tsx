import { useState, type FormEvent } from 'react';
import { useLocation, useNavigate } from 'react-router-dom';
import { AppLink } from '../../components/ui/AppLink';
import { Button } from '../../components/ui/Button';
import { FormField, fieldDescriptionIds } from '../../components/ui/FormField';
import { Input } from '../../components/ui/Input';
import { PasswordInput } from '../../components/ui/PasswordInput';
import { useAuth } from '../../lib/auth';
import { isApiError } from '../../lib/errors';
import { safeReturnTo } from '../../lib/returnTo';
import { AuthErrorSummary } from './AuthErrorSummary';

export function LoginPage() {
  const { login } = useAuth();
  const navigate = useNavigate();
  const location = useLocation();
  const returnTo = safeReturnTo(new URLSearchParams(location.search).get('returnTo'));
  const [email, setEmail] = useState('');
  const [password, setPassword] = useState('');
  const [errors, setErrors] = useState<Record<string, string>>({});
  const [formError, setFormError] = useState<string | null>(null);
  const [correlationId, setCorrelationId] = useState<string | undefined>();
  const [busy, setBusy] = useState(false);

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
    setFormError(null);
    if (Object.keys(next).length > 0) {
      return;
    }

    setBusy(true);
    try {
      await login(email.trim(), password);
      navigate(returnTo ?? '/', { replace: true });
    } catch (error) {
      if (isApiError(error)) {
        const fieldErrors = Object.fromEntries(
          error.violations
            .filter((violation) => violation.field === 'email' || violation.field === 'password')
            .map((violation) => [violation.field, violation.message]),
        );
        setErrors(fieldErrors);
        setFormError(error.message);
        setCorrelationId(error.correlationId);
      } else {
        setFormError('Sign in failed. Try again.');
      }
    } finally {
      setBusy(false);
    }
  }

  return (
    <div className="mx-auto flex max-w-[420px] flex-col gap-6">
      <div className="flex flex-col gap-2">
        <h1 className="text-3xl">Log in</h1>
        <p className="text-base text-text">Sign in to manage your listings, orders and inquiries.</p>
      </div>
      {formError ? (
        <AuthErrorSummary title="Could not sign in" message={formError} correlationId={correlationId} />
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
        <Button type="submit" busy={busy}>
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
