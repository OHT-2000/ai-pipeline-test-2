import { useState } from 'react';
import { useNavigate } from 'react-router-dom';
import { Alert } from '../../components/ui/Alert';
import { AppLink } from '../../components/ui/AppLink';
import { Button } from '../../components/ui/Button';
import { PlaceholderPage } from '../../components/pages/PlaceholderPage';
import { useAuth } from '../../lib/auth';
import { isApiError } from '../../lib/errors';
import { authApi } from '../auth/authApi';

export function PrivacyPage() {
  const { user, updateUser } = useAuth();
  const navigate = useNavigate();
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState<string | null>(null);

  if (user?.status !== 'PENDING_DELETION') {
    return (
      <PlaceholderPage
        title="Privacy"
        description="Consent history, data export and erasure requests arrive with the privacy feature. This page is a shell placeholder."
      />
    );
  }

  async function cancelDeletion() {
    setError(null);
    setBusy(true);
    try {
      await authApi.cancelErasure();
      updateUser({
        id: user!.id,
        email: user!.email ?? '',
        displayName: user!.displayName,
        roles: user!.roles,
        status: 'ACTIVE',
      });
      navigate('/account', { replace: true });
    } catch (cause) {
      setError(isApiError(cause) ? cause.message : 'The deletion request could not be cancelled. Try again.');
    } finally {
      setBusy(false);
    }
  }

  return (
    <div className="mx-auto flex max-w-[640px] flex-col gap-4">
      <h1 className="text-3xl">Privacy</h1>
      <Alert variant="warning" title="This account is pending deletion">
        Your account is in the deletion grace period. Cancel the deletion to keep your account.
      </Alert>
      {error ? (
        <Alert variant="danger" title="Could not cancel deletion">
          {error}
        </Alert>
      ) : null}
      <div className="flex flex-wrap items-center gap-4">
        <Button type="button" busy={busy} onClick={() => void cancelDeletion()}>
          Cancel deletion
        </Button>
        <AppLink to="/">Back to home</AppLink>
      </div>
    </div>
  );
}
