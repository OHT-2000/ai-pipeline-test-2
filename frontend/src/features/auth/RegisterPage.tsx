import { useState, type FormEvent } from 'react';
import { useNavigate } from 'react-router-dom';
import { AppLink } from '../../components/ui/AppLink';
import { Button } from '../../components/ui/Button';
import { FormField, fieldDescriptionIds } from '../../components/ui/FormField';
import { Input } from '../../components/ui/Input';
import { PasswordInput } from '../../components/ui/PasswordInput';
import { useAuth } from '../../lib/auth';
import { isApiError } from '../../lib/errors';
import { AuthErrorSummary } from './AuthErrorSummary';

const TERMS_VERSION = '2026-01-01';
const PRIVACY_VERSION = '2026-01-01';

export function RegisterPage() {
  const { register } = useAuth();
  const navigate = useNavigate();
  const [displayName, setDisplayName] = useState('');
  const [email, setEmail] = useState('');
  const [password, setPassword] = useState('');
  const [phone, setPhone] = useState('');
  const [city, setCity] = useState('');
  const [acceptedTerms, setAcceptedTerms] = useState(false);
  const [acceptedPrivacy, setAcceptedPrivacy] = useState(false);
  const [marketingOptIn, setMarketingOptIn] = useState(false);
  const [errors, setErrors] = useState<Record<string, string>>({});
  const [formError, setFormError] = useState<string | null>(null);
  const [correlationId, setCorrelationId] = useState<string | undefined>();
  const [busy, setBusy] = useState(false);

  async function submit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    const next: Record<string, string> = {};
    if (!displayName.trim()) {
      next.displayName = 'Enter your display name.';
    }
    if (!email.trim()) {
      next.email = 'Enter your email address.';
    }
    if (!password) {
      next.password = 'Choose a password.';
    }
    setErrors(next);
    setFormError(null);
    if (Object.keys(next).length > 0) {
      return;
    }
    if (!acceptedTerms || !acceptedPrivacy) {
      setFormError('Accept the terms and privacy notice to create an account.');
      return;
    }

    setBusy(true);
    try {
      await register({
        displayName: displayName.trim(),
        email: email.trim(),
        password,
        phone: phone.trim() || undefined,
        city: city.trim() || undefined,
        acceptedTerms,
        acceptedPrivacy,
        marketingOptIn,
        termsVersion: TERMS_VERSION,
        privacyVersion: PRIVACY_VERSION,
      });
      navigate('/account', { replace: true });
    } catch (error) {
      if (isApiError(error)) {
        const fieldErrors = Object.fromEntries(
          error.violations
            .filter((violation) =>
              ['displayName', 'email', 'password', 'phone', 'city'].includes(violation.field),
            )
            .map((violation) => [violation.field, violation.message]),
        );
        setErrors(fieldErrors);
        setFormError(error.message);
        setCorrelationId(error.correlationId);
      } else {
        setFormError('Registration failed. Try again.');
      }
    } finally {
      setBusy(false);
    }
  }

  return (
    <div className="mx-auto flex max-w-[420px] flex-col gap-6">
      <div className="flex flex-col gap-2">
        <h1 className="text-3xl">Create an account</h1>
        <p className="text-base text-text">Registration lets you buy, sell and follow your orders.</p>
      </div>
      {formError ? (
        <AuthErrorSummary title="Could not create account" message={formError} correlationId={correlationId} />
      ) : null}
      <form className="flex flex-col gap-4" onSubmit={submit} noValidate>
        <FormField id="register-name" label="Display name" required error={errors.displayName}>
          <Input
            id="register-name"
            name="displayName"
            autoComplete="name"
            value={displayName}
            onChange={(event) => setDisplayName(event.target.value)}
            invalid={Boolean(errors.displayName)}
            aria-describedby={fieldDescriptionIds('register-name', { error: errors.displayName })}
          />
        </FormField>
        <FormField id="register-email" label="Email" required error={errors.email}>
          <Input
            id="register-email"
            name="email"
            type="email"
            autoComplete="email"
            value={email}
            onChange={(event) => setEmail(event.target.value)}
            invalid={Boolean(errors.email)}
            aria-describedby={fieldDescriptionIds('register-email', { error: errors.email })}
          />
        </FormField>
        <FormField
          id="register-password"
          label="Password"
          required
          help="Use 12–128 characters with at least three of: lower case, upper case, number, symbol."
          error={errors.password}
        >
          <PasswordInput
            id="register-password"
            name="password"
            autoComplete="new-password"
            value={password}
            onChange={(event) => setPassword(event.target.value)}
            invalid={Boolean(errors.password)}
            aria-describedby={fieldDescriptionIds('register-password', {
              help: 'Use 12–128 characters with at least three of: lower case, upper case, number, symbol.',
              error: errors.password,
            })}
          />
        </FormField>
        <div className="grid gap-4 tablet:grid-cols-2">
          <FormField id="register-phone" label="Phone" optional error={errors.phone}>
            <Input
              id="register-phone"
              name="phone"
              type="tel"
              autoComplete="tel"
              value={phone}
              onChange={(event) => setPhone(event.target.value)}
              invalid={Boolean(errors.phone)}
            />
          </FormField>
          <FormField id="register-city" label="City" optional error={errors.city}>
            <Input
              id="register-city"
              name="city"
              autoComplete="address-level2"
              value={city}
              onChange={(event) => setCity(event.target.value)}
              invalid={Boolean(errors.city)}
            />
          </FormField>
        </div>
        <fieldset className="flex flex-col gap-3">
          <legend className="text-sm font-medium text-text">Agreements</legend>
          <label className="flex items-start gap-2 text-sm text-text">
            <input
              type="checkbox"
              name="acceptedTerms"
              checked={acceptedTerms}
              onChange={(event) => setAcceptedTerms(event.target.checked)}
              className="mt-1 h-4 w-4"
            />
            <span>I accept the terms of use.</span>
          </label>
          <label className="flex items-start gap-2 text-sm text-text">
            <input
              type="checkbox"
              name="acceptedPrivacy"
              checked={acceptedPrivacy}
              onChange={(event) => setAcceptedPrivacy(event.target.checked)}
              className="mt-1 h-4 w-4"
            />
            <span>I have read the privacy notice.</span>
          </label>
          <label className="flex items-start gap-2 text-sm text-text">
            <input
              type="checkbox"
              name="marketingOptIn"
              checked={marketingOptIn}
              onChange={(event) => setMarketingOptIn(event.target.checked)}
              className="mt-1 h-4 w-4"
            />
            <span>Send me occasional marketplace news (optional).</span>
          </label>
        </fieldset>
        <Button type="submit" busy={busy}>
          Create account
        </Button>
      </form>
      <AppLink to="/login">Already have an account? Log in</AppLink>
    </div>
  );
}
