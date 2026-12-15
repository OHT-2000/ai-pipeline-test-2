import { useEffect, useRef, useState } from 'react';
import { Alert } from '../../components/ui/Alert';
import { Button } from '../../components/ui/Button';
import { Dialog } from '../../components/ui/Dialog';
import { useAuth } from '../../lib/auth';
import { isApiError } from '../../lib/errors';
import { adminUsersApi, type AdminUser } from './adminUsersApi';
import { RoleBadge, StatusBadge } from './RoleBadge';

type ManageableRole = 'MODERATOR' | 'ADMIN';

export interface RoleEditorProps {
  user: AdminUser | null;
  open: boolean;
  onOpenChange: (open: boolean) => void;
  onUpdated: (user: AdminUser) => void;
}

export function RoleEditor({ user, open, onOpenChange, onUpdated }: RoleEditorProps) {
  const { user: actor } = useAuth();
  const [current, setCurrent] = useState<AdminUser | null>(user);
  const [busy, setBusy] = useState<ManageableRole | null>(null);
  const [pendingRevoke, setPendingRevoke] = useState<ManageableRole | null>(null);
  const [error, setError] = useState<string | null>(null);
  const [announcement, setAnnouncement] = useState('');
  const errorRef = useRef<HTMLDivElement>(null);

  useEffect(() => {
    setCurrent(user);
  }, [user]);

  useEffect(() => {
    setError(null);
    setPendingRevoke(null);
    setAnnouncement('');
  }, [open]);

  useEffect(() => {
    if (error) {
      errorRef.current?.focus();
    }
  }, [error]);

  if (!current) {
    return null;
  }

  const isSelf = actor?.id === current.id;
  const has = (role: string) => current.roles.includes(role);

  async function change(role: ManageableRole, action: 'grant' | 'revoke') {
    if (!current || busy || isSelf) {
      return;
    }
    setBusy(role);
    setError(null);
    setPendingRevoke(null);
    try {
      const updated =
        action === 'grant'
          ? await adminUsersApi.grant(current.id, role)
          : await adminUsersApi.revoke(current.id, role);
      setCurrent(updated);
      onUpdated(updated);
      setAnnouncement(`${role.toLowerCase()} ${action === 'grant' ? 'granted' : 'revoked'}.`);
    } catch (reason) {
      setError(
        isApiError(reason)
          ? reason.message
          : 'The role could not be changed. Try again.',
      );
    } finally {
      setBusy(null);
    }
  }

  function requestRevoke(role: ManageableRole) {
    setPendingRevoke(role);
    setError(null);
  }

  return (
    <Dialog
      open={open}
      onOpenChange={(next) => {
        if (!busy) {
          onOpenChange(next);
        }
      }}
      title={`Edit roles for ${current.displayName}`}
      description="USER and SELLER are assigned automatically and cannot be changed here."
    >
      <div className="space-y-4">
        <div className="flex flex-wrap items-center gap-2">
          {current.roles.map((role) => (
            <RoleBadge key={role} role={role} />
          ))}
          <StatusBadge status={current.status} />
        </div>
        <p className="text-sm text-text-muted">{current.email}</p>

        {isSelf ? (
          <Alert variant="info" title="You cannot change your own role">
            Ask another admin to change your roles.
          </Alert>
        ) : null}

        {error ? (
          <div ref={errorRef} tabIndex={-1} className="focus-ring rounded-md">
            <Alert variant="danger" title="Role change failed">
              {error}
            </Alert>
          </div>
        ) : null}

        {announcement ? (
          <p role="status" className="text-sm text-success">
            {announcement}
          </p>
        ) : null}

        {pendingRevoke ? (
          <Alert variant="warning" title={`Remove ${pendingRevoke.toLowerCase()}?`}>
            <p>The user loses this role immediately.</p>
            <div className="mt-3 flex flex-wrap gap-3">
              <Button variant="danger" busy={busy === pendingRevoke} onClick={() => change(pendingRevoke, 'revoke')}>
                Confirm revoke
              </Button>
              <Button variant="secondary" onClick={() => setPendingRevoke(null)}>
                Cancel
              </Button>
            </div>
          </Alert>
        ) : null}

        <div className="flex flex-wrap gap-3">
          <Button
            variant={has('MODERATOR') ? 'danger' : 'secondary'}
            disabled={isSelf || pendingRevoke !== null}
            busy={busy === 'MODERATOR'}
            onClick={() => (has('MODERATOR') ? requestRevoke('MODERATOR') : change('MODERATOR', 'grant'))}
          >
            {has('MODERATOR') ? 'Revoke moderator' : 'Grant moderator'}
          </Button>
          <Button
            variant={has('ADMIN') ? 'danger' : 'secondary'}
            disabled={isSelf || pendingRevoke !== null}
            busy={busy === 'ADMIN'}
            onClick={() => (has('ADMIN') ? requestRevoke('ADMIN') : change('ADMIN', 'grant'))}
          >
            {has('ADMIN') ? 'Revoke admin' : 'Grant admin'}
          </Button>
        </div>
        {has('ADMIN') && !error ? (
          <p className="text-sm text-text-muted">The last admin cannot be removed.</p>
        ) : null}
      </div>
    </Dialog>
  );
}
