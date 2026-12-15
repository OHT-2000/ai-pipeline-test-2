import { useEffect, useState } from 'react';
import { Alert } from '../../components/ui/Alert';
import { Button } from '../../components/ui/Button';
import { EmptyState } from '../../components/ui/EmptyState';
import { Input } from '../../components/ui/Input';
import { Skeleton } from '../../components/ui/Skeleton';
import { isApiError } from '../../lib/errors';
import { adminUsersApi, type AdminUser, type AdminUserPage } from './adminUsersApi';
import { RoleBadge, StatusBadge } from './RoleBadge';
import { RoleEditor } from './RoleEditor';

function formatDate(value: string | null): string {
  if (!value) {
    return 'Never';
  }
  return new Intl.DateTimeFormat('en', { dateStyle: 'medium' }).format(new Date(value));
}

export function UserListPage() {
  const [query, setQuery] = useState('');
  const [debouncedQuery, setDebouncedQuery] = useState('');
  const [role, setRole] = useState('');
  const [status, setStatus] = useState('');
  const [page, setPage] = useState(0);
  const [data, setData] = useState<AdminUserPage | null>(null);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState<string | null>(null);
  const [selected, setSelected] = useState<AdminUser | null>(null);

  useEffect(() => {
    const timer = window.setTimeout(() => setDebouncedQuery(query.trim()), 300);
    return () => window.clearTimeout(timer);
  }, [query]);

  useEffect(() => {
    let cancelled = false;
    setLoading(true);
    setError(null);
    adminUsersApi
      .list({ query: debouncedQuery, role, status, page, size: 20 })
      .then((result) => {
        if (!cancelled) {
          setData(result);
        }
      })
      .catch((reason: unknown) => {
        if (!cancelled) {
          setError(isApiError(reason) ? reason.message : 'The user list could not be loaded.');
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
  }, [debouncedQuery, role, status, page]);

  function replaceUser(updated: AdminUser) {
    setData((current) =>
      current
        ? { ...current, content: current.content.map((user) => (user.id === updated.id ? updated : user)) }
        : current,
    );
    setSelected((current) => (current?.id === updated.id ? updated : current));
  }

  const totalPages = data?.totalPages ?? 0;

  return (
    <section className="space-y-6">
      <header className="space-y-2">
        <h1>Users</h1>
        <p className="text-text-muted">Search users and manage moderator and admin roles.</p>
      </header>

      <div className="grid gap-3 tablet:grid-cols-2 desktop:grid-cols-3">
        <label className="space-y-1 text-sm">
          <span className="font-medium">Search</span>
          <Input
            type="search"
            value={query}
            placeholder="Email or display name"
            onChange={(event) => {
              setQuery(event.target.value);
              setPage(0);
            }}
          />
        </label>
        <label className="space-y-1 text-sm">
          <span className="font-medium">Role</span>
          <select
            className="focus-ring min-h-control w-full rounded-sm border border-border-control bg-surface px-3 text-sm"
            value={role}
            onChange={(event) => {
              setRole(event.target.value);
              setPage(0);
            }}
          >
            <option value="">All roles</option>
            <option value="USER">User</option>
            <option value="SELLER">Seller</option>
            <option value="MODERATOR">Moderator</option>
            <option value="ADMIN">Admin</option>
          </select>
        </label>
        <label className="space-y-1 text-sm">
          <span className="font-medium">Status</span>
          <select
            className="focus-ring min-h-control w-full rounded-sm border border-border-control bg-surface px-3 text-sm"
            value={status}
            onChange={(event) => {
              setStatus(event.target.value);
              setPage(0);
            }}
          >
            <option value="">All statuses</option>
            <option value="ACTIVE">Active</option>
            <option value="SUSPENDED">Suspended</option>
            <option value="PENDING_DELETION">Pending deletion</option>
          </select>
        </label>
      </div>

      {error ? (
        <Alert variant="danger" title="User list unavailable">
          {error}
        </Alert>
      ) : null}

      {loading ? (
        <div className="space-y-2" aria-label="Loading users">
          <Skeleton className="h-10 w-full" />
          <Skeleton className="h-10 w-full" />
          <Skeleton className="h-10 w-full" />
        </div>
      ) : data && data.content.length === 0 ? (
        <EmptyState
          title="No users found"
          description="Try a different search term or clear the filters."
          action={
            <Button
              variant="secondary"
              onClick={() => {
                setQuery('');
                setRole('');
                setStatus('');
                setPage(0);
              }}
            >
              Clear filters
            </Button>
          }
        />
      ) : data ? (
        <>
          <div className="hidden tablet:block">
            <table className="w-full border-collapse text-left text-sm">
              <caption className="sr-only">Users with roles, status and last login</caption>
              <thead>
                <tr className="border-b border-border">
                  <th scope="col" className="px-3 py-2">Email</th>
                  <th scope="col" className="px-3 py-2">Display name</th>
                  <th scope="col" className="px-3 py-2">Roles</th>
                  <th scope="col" className="px-3 py-2">Status</th>
                  <th scope="col" className="px-3 py-2">Last login</th>
                  <th scope="col" className="px-3 py-2">Actions</th>
                </tr>
              </thead>
              <tbody>
                {data.content.map((user) => (
                  <tr key={user.id} className="border-b border-border">
                    <td className="px-3 py-3">{user.email}</td>
                    <td className="px-3 py-3">{user.displayName}</td>
                    <td className="px-3 py-3">
                      <div className="flex flex-wrap gap-1">
                        {user.roles.map((item) => (
                          <RoleBadge key={item} role={item} />
                        ))}
                      </div>
                    </td>
                    <td className="px-3 py-3"><StatusBadge status={user.status} /></td>
                    <td className="px-3 py-3">{formatDate(user.lastLoginAt)}</td>
                    <td className="px-3 py-3">
                      <Button variant="secondary" onClick={() => setSelected(user)}>
                        Edit roles for {user.displayName}
                      </Button>
                    </td>
                  </tr>
                ))}
              </tbody>
            </table>
          </div>

          <ul className="grid gap-3 tablet:hidden">
            {data.content.map((user) => (
              <li key={user.id} className="rounded-md border border-border bg-surface p-4">
                <div className="flex items-start justify-between gap-3">
                  <div>
                    <p className="font-semibold">{user.displayName}</p>
                    <p className="break-all text-sm text-text-muted">{user.email}</p>
                  </div>
                  <StatusBadge status={user.status} />
                </div>
                <div className="mt-3 flex flex-wrap gap-1">
                  {user.roles.map((item) => (
                    <RoleBadge key={item} role={item} />
                  ))}
                </div>
                <p className="mt-3 text-sm text-text-muted">Last login: {formatDate(user.lastLoginAt)}</p>
                <Button variant="secondary" className="mt-3" onClick={() => setSelected(user)}>
                  Edit roles for {user.displayName}
                </Button>
              </li>
            ))}
          </ul>

          <nav aria-label="User list pagination" className="flex flex-wrap items-center justify-between gap-3">
            <Button variant="secondary" disabled={page === 0} onClick={() => setPage((value) => value - 1)}>
              Previous
            </Button>
            <p className="text-sm text-text-muted">
              Page {page + 1} of {Math.max(1, totalPages)} · {data.totalElements} users
            </p>
            <Button
              variant="secondary"
              disabled={page + 1 >= totalPages}
              onClick={() => setPage((value) => value + 1)}
            >
              Next
            </Button>
          </nav>
        </>
      ) : null}

      <RoleEditor
        user={selected}
        open={selected !== null}
        onOpenChange={(open) => {
          if (!open) {
            setSelected(null);
          }
        }}
        onUpdated={replaceUser}
      />
    </section>
  );
}
