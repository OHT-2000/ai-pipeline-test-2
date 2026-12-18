import { useEffect, useRef, useState, type FormEvent } from 'react';
import { Alert } from '../../components/ui/Alert';
import { AppLink } from '../../components/ui/AppLink';
import { Button } from '../../components/ui/Button';
import { FormField, fieldDescriptionIds } from '../../components/ui/FormField';
import { Input } from '../../components/ui/Input';
import { PasswordInput } from '../../components/ui/PasswordInput';
import { useToast } from '../../components/feedback/Toast';
import { useAuth } from '../../lib/auth';
import { isApiError } from '../../lib/errors';
import { focusMainHeading } from '../../lib/focus';
import { authApi, type ProfilePatch, type ProfileView } from '../auth/authApi';
import { AuthErrorSummary } from '../auth/AuthErrorSummary';

export function AccountPage() {
  const { user, updateUser, signOut } = useAuth();
  const { showToast } = useToast();
  const initialFocusDone = useRef(false);
  const [profile, setProfile] = useState<ProfileView | null>(null);
  const [loading, setLoading] = useState(true);
  const [loadError, setLoadError] = useState<string | null>(null);
  const [loadErrorCode, setLoadErrorCode] = useState<string | null>(null);
  const [cancelBusy, setCancelBusy] = useState(false);
  const [cancelError, setCancelError] = useState<string | null>(null);
  const [displayName, setDisplayName] = useState('');
  const [phone, setPhone] = useState('');
  const [city, setCity] = useState('');
  const [contactSharing, setContactSharing] = useState(false);
  const [profileErrors, setProfileErrors] = useState<Record<string, string>>({});
  const [profileError, setProfileError] = useState<string | null>(null);
  const [profileCorrelationId, setProfileCorrelationId] = useState<string | null>(null);
  const [profileBusy, setProfileBusy] = useState(false);
  const [sharingBusy, setSharingBusy] = useState(false);
  const [marketingBusy, setMarketingBusy] = useState(false);
  const [marketingError, setMarketingError] = useState<string | null>(null);
  const [phoneDirty, setPhoneDirty] = useState(false);
  const [currentPassword, setCurrentPassword] = useState('');
  const [newPassword, setNewPassword] = useState('');
  const [passwordConfirmation, setPasswordConfirmation] = useState('');
  const [passwordError, setPasswordError] = useState<string | null>(null);
  const [passwordCorrelationId, setPasswordCorrelationId] = useState<string | null>(null);
  const [passwordBusy, setPasswordBusy] = useState(false);

  useEffect(() => {
    let cancelled = false;
    authApi
      .profile()
      .then((view) => {
        if (!cancelled) {
          applyProfile(view);
        }
      })
      .catch((error: unknown) => {
        if (!cancelled) {
          setLoadError(isApiError(error) ? error.message : 'Your profile could not be loaded.');
          setLoadErrorCode(isApiError(error) ? error.code ?? null : null);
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
  }, []);

  useEffect(() => {
    if (!loading && profile && !initialFocusDone.current) {
      initialFocusDone.current = true;
      focusMainHeading();
    }
  }, [loading, profile]);

  function applyProfile(view: ProfileView) {
    setProfile(view);
    setDisplayName(view.displayName);
    setPhone(view.phone ?? '');
    setPhoneDirty(false);
    setCity(view.city ?? '');
    setContactSharing(view.contactSharingEnabled);
  }

  async function saveProfile(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    setProfileErrors({});
    setProfileError(null);
    setProfileCorrelationId(null);
    if (!displayName.trim()) {
      setProfileErrors({ displayName: 'Enter your display name.' });
      return;
    }
    const patch: ProfilePatch = {
      displayName: displayName.trim(),
      city: city.trim(),
    };
    const loadedPhone = profile?.phone ?? null;
    if (loadedPhone !== null || phone.trim() !== '') {
      patch.phone = phone.trim();
    }
    setProfileBusy(true);
    try {
      const updated = await authApi.updateProfile(patch);
      const submittedPhone = phone;
      applyProfile(updated);
      if (updated.phone === null && submittedPhone.trim() !== '') {
        setPhone(submittedPhone);
        setPhoneDirty(false);
      }
      updateUser({
        id: updated.id,
        email: updated.email ?? user?.email ?? '',
        displayName: updated.displayName,
        roles: updated.roles,
        status: updated.status,
      });
      showToast({ title: 'Profile saved', variant: 'success' });
    } catch (error) {
      if (isApiError(error)) {
        const fieldErrors = Object.fromEntries(
          error.violations
            .filter((violation) => ['displayName', 'phone', 'city'].includes(violation.field))
            .map((violation) => [violation.field, violation.message]),
        );
        setProfileErrors(fieldErrors);
        setProfileError(Object.keys(fieldErrors).length > 0 ? null : error.message);
        setProfileCorrelationId(error.correlationId ?? null);
      } else {
        setProfileError('Your changes could not be saved. Try again.');
        setProfileCorrelationId(null);
      }
    } finally {
      setProfileBusy(false);
    }
  }

  async function updateSharing(next: boolean) {
    setProfileError(null);
    setProfileCorrelationId(null);
    setSharingBusy(true);
    setContactSharing(next);
    try {
      const patch: ProfilePatch = { contactSharingEnabled: next };
      if (next && phoneDirty) {
        patch.phone = phone.trim();
      }
      const updated = await authApi.updateProfile(patch);
      setProfile(updated);
      setContactSharing(updated.contactSharingEnabled);
      if (next && updated.phone !== null) {
        setPhone(updated.phone);
        setPhoneDirty(false);
      }
      showToast({
        title: updated.contactSharingEnabled ? 'Contact sharing enabled' : 'Contact sharing disabled',
        description: updated.contactSharingEnabled
          ? updated.phone !== null
            ? 'Your email and phone now appear on your active listings.'
            : 'Your email now appears on your active listings. Add a phone to share it too.'
          : 'Your contact details are now private.',
        variant: 'success',
      });
    } catch (error) {
      setContactSharing(profile?.contactSharingEnabled ?? false);
      setProfileError(isApiError(error) ? error.message : 'Your contact-sharing choice could not be saved. Try again.');
      setProfileCorrelationId(isApiError(error) ? error.correlationId ?? null : null);
    } finally {
      setSharingBusy(false);
    }
  }

  async function updateMarketing(next: boolean) {
    setMarketingError(null);
    setMarketingBusy(true);
    try {
      const updated = await authApi.updateProfile({ marketingOptIn: next });
      setProfile(updated);
      showToast({
        title: next ? 'Marketing emails enabled' : 'Marketing emails disabled',
        description: next
          ? 'You will receive occasional marketplace emails. You can opt out at any time.'
          : 'You will no longer receive marketing emails.',
        variant: 'success',
      });
    } catch (error) {
      setMarketingError(
        isApiError(error) ? error.message : 'Your marketing preference could not be saved. Try again.',
      );
    } finally {
      setMarketingBusy(false);
    }
  }

  async function changePassword(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    setPasswordError(null);
    setPasswordCorrelationId(null);
    if (!currentPassword || !newPassword) {
      setPasswordError('Enter your current password and a new password.');
      return;
    }
    if (newPassword !== passwordConfirmation) {
      setPasswordError('The new passwords do not match.');
      return;
    }
    setPasswordBusy(true);
    try {
      await authApi.changePassword(currentPassword, newPassword);
      setCurrentPassword('');
      setNewPassword('');
      setPasswordConfirmation('');
      signOut('/login');
      showToast({ title: 'Password changed', description: 'Sign in with your new password.', variant: 'success' });
    } catch (error) {
      setPasswordError(isApiError(error) ? error.message : 'The password could not be changed. Try again.');
      setPasswordCorrelationId(isApiError(error) ? error.correlationId ?? null : null);
    } finally {
      setPasswordBusy(false);
    }
  }

  async function cancelDeletion() {
    setCancelError(null);
    setCancelBusy(true);
    try {
      await authApi.cancelErasure();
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

  if (loading) {
    return (
      <div className="mx-auto flex max-w-[640px] flex-col gap-4">
        <h1 className="text-3xl">Account</h1>
        <p role="status" className="text-text-muted">Loading your account…</p>
      </div>
    );
  }

  if (loadErrorCode === 'MARKETPLACE_ACCOUNT_PENDING_DELETION') {
    return (
      <div className="mx-auto flex max-w-[640px] flex-col gap-4">
        <h1 className="text-3xl">Account scheduled for deletion</h1>
        <Alert variant="warning" title="This account is pending deletion">
          Your account is in the deletion grace period. Cancel the deletion to keep your account.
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

  if (loadError || !profile) {
    return (
      <div className="mx-auto flex max-w-[640px] flex-col gap-4">
        <h1 className="text-3xl">Account</h1>
        <Alert variant="danger" title="Account unavailable">
          {loadError ?? 'Your profile could not be loaded.'}
        </Alert>
      </div>
    );
  }

  const sharingConsent = profile.consents.find((consent) => consent.type === 'CONTACT_SHARING');
  const marketingEnabled = profile.consents.some(
    (consent) => consent.type === 'MARKETING' && consent.revokedAt === null,
  );
  const sharingExplanation =
    'When this is on, your email and phone appear on your active listings. You can turn it off at any time.';
  const sharingState = sharingBusy
    ? 'Saving your contact-sharing choice…'
    : profile.contactSharingEnabled
      ? 'Your contact details are currently visible on your active listings.'
      : 'Your contact details stay private. Only you can see them.';

  return (
    <div className="mx-auto flex max-w-[640px] flex-col gap-8">
      <div className="flex flex-col gap-2">
        <h1 className="text-3xl">Account</h1>
        <p className="text-base text-text">
          Signed in as {profile.email ?? user?.email ?? 'your account'}. Your roles: {profile.roles.join(', ')}.
        </p>
      </div>

      <section aria-labelledby="profile-heading" className="flex flex-col gap-4">
        <h2 id="profile-heading" className="text-2xl">Profile</h2>
        {profileError || Object.keys(profileErrors).length > 0 ? (
          <AuthErrorSummary
            title="Could not save profile"
            message={profileError ?? Object.values(profileErrors).join(' ')}
            correlationId={profileCorrelationId ?? undefined}
            items={Object.entries(profileErrors).map(([field, message]) => ({
              fieldId: field === 'displayName' ? 'account-name' : `account-${field}`,
              message,
            }))}
          />
        ) : null}
        <form className="flex flex-col gap-4" onSubmit={saveProfile} noValidate>
          <FormField id="account-name" label="Display name" required error={profileErrors.displayName}>
            <Input
              id="account-name"
              name="displayName"
              autoComplete="name"
              value={displayName}
              onChange={(event) => setDisplayName(event.target.value)}
              invalid={Boolean(profileErrors.displayName)}
              aria-describedby={fieldDescriptionIds('account-name', { error: profileErrors.displayName })}
            />
          </FormField>
          <div className="grid gap-4 tablet:grid-cols-2">
            <FormField
              id="account-phone"
              label="Phone"
              optional
              help={profile.phone === null ? 'Your phone is saved but hidden while contact sharing is off.' : undefined}
              error={profileErrors.phone}
            >
              <Input
                id="account-phone"
                name="phone"
                type="tel"
                autoComplete="tel"
                value={phone}
                onChange={(event) => {
                  setPhone(event.target.value);
                  setPhoneDirty(true);
                }}
                invalid={Boolean(profileErrors.phone)}
                aria-describedby={fieldDescriptionIds('account-phone', {
                  help: profile.phone === null ? 'Your phone is saved but hidden while contact sharing is off.' : undefined,
                  error: profileErrors.phone,
                })}
              />
            </FormField>
            <FormField id="account-city" label="City" optional error={profileErrors.city}>
              <Input
                id="account-city"
                name="city"
                autoComplete="address-level2"
                value={city}
                onChange={(event) => setCity(event.target.value)}
                invalid={Boolean(profileErrors.city)}
              />
            </FormField>
          </div>
          <div className="flex flex-col gap-2 rounded-md border border-border p-4">
            <label htmlFor="contact-sharing" className="flex items-start gap-3 text-sm text-text">
              <input
                id="contact-sharing"
                name="contactSharingEnabled"
                type="checkbox"
                role="switch"
                aria-checked={contactSharing}
                checked={contactSharing}
                disabled={sharingBusy}
                onChange={(event) => void updateSharing(event.target.checked)}
                className="mt-1 h-4 w-4"
              />
              <span>
                <span className="block font-medium">Share my contact details with trading partners</span>
                <span className="block text-text-muted">{sharingExplanation}</span>
                <span className="block text-text-muted">{sharingState}</span>
              </span>
            </label>
            <p className="text-sm text-text-muted">
              {sharingConsent?.revokedAt
                ? `Sharing was turned off on ${new Date(sharingConsent.revokedAt).toLocaleDateString()}.`
                : sharingConsent
                  ? `Sharing has been on since ${new Date(sharingConsent.grantedAt).toLocaleDateString()}.`
                  : 'Sharing has never been enabled.'}
            </p>
          </div>
          <div className="flex flex-col gap-2 rounded-md border border-border p-4">
            <label htmlFor="marketing-opt-in" className="flex items-start gap-3 text-sm text-text">
              <input
                id="marketing-opt-in"
                name="marketingOptIn"
                type="checkbox"
                checked={marketingEnabled}
                disabled={marketingBusy}
                onChange={(event) => void updateMarketing(event.target.checked)}
                className="mt-1 h-4 w-4"
              />
              <span>
                <span className="block font-medium">Receive marketing emails</span>
                <span className="block text-text-muted">
                  Occasional offers, new features and marketplace news. You can opt out at any time.
                </span>
              </span>
            </label>
            {marketingError ? (
              <p role="alert" className="text-sm text-danger">{marketingError}</p>
            ) : null}
          </div>
          <Button type="submit" busy={profileBusy}>
            Save profile
          </Button>
        </form>
      </section>

      <section aria-labelledby="password-heading" className="flex flex-col gap-4">
        <h2 id="password-heading" className="text-2xl">Password</h2>
        <p className="text-sm text-text-muted">
          Changing your password signs out every session, including this one.
        </p>
        {passwordError ? (
          <AuthErrorSummary
            title="Could not change password"
            message={passwordError}
            correlationId={passwordCorrelationId ?? undefined}
          />
        ) : null}
        <form className="flex flex-col gap-4" onSubmit={changePassword} noValidate>
          <FormField id="current-password" label="Current password" required>
            <PasswordInput
              id="current-password"
              name="currentPassword"
              autoComplete="current-password"
              value={currentPassword}
              onChange={(event) => setCurrentPassword(event.target.value)}
            />
          </FormField>
          <FormField
            id="new-password"
            label="New password"
            required
            help="Use 12–128 characters with at least three of: lower case, upper case, number, symbol."
          >
            <PasswordInput
              id="new-password"
              name="newPassword"
              autoComplete="new-password"
              value={newPassword}
              onChange={(event) => setNewPassword(event.target.value)}
              aria-describedby={fieldDescriptionIds('new-password', {
                help: 'Use 12–128 characters with at least three of: lower case, upper case, number, symbol.',
              })}
            />
          </FormField>
          <FormField id="confirm-password" label="Confirm new password" required>
            <PasswordInput
              id="confirm-password"
              name="confirmPassword"
              autoComplete="new-password"
              value={passwordConfirmation}
              onChange={(event) => setPasswordConfirmation(event.target.value)}
            />
          </FormField>
          <Button type="submit" busy={passwordBusy}>
            Change password
          </Button>
        </form>
      </section>

      <section aria-labelledby="privacy-heading" className="flex flex-col gap-2">
        <h2 id="privacy-heading" className="text-2xl">Privacy</h2>
        <p className="text-sm text-text-muted">
          Request an export of your data or manage deletion from the privacy page.
        </p>
        <AppLink to="/privacy">Open privacy settings</AppLink>
      </section>
    </div>
  );
}
