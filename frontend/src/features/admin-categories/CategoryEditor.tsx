import { useEffect, useRef, useState } from 'react';
import { Alert } from '../../components/ui/Alert';
import { Button } from '../../components/ui/Button';
import { Dialog } from '../../components/ui/Dialog';
import { Input } from '../../components/ui/Input';
import { isApiError } from '../../lib/errors';
import { adminCategoriesApi, type Category } from './adminCategoriesApi';

export interface CategoryEditorProps {
  category: Category | null;
  open: boolean;
  onOpenChange: (open: boolean) => void;
  onSaved: (category: Category) => void;
  onDeleted: (id: string) => void;
}

export function CategoryEditor({ category, open, onOpenChange, onSaved, onDeleted }: CategoryEditorProps) {
  const [slug, setSlug] = useState('');
  const [name, setName] = useState('');
  const [sortOrder, setSortOrder] = useState(0);
  const [active, setActive] = useState(true);
  const [busy, setBusy] = useState(false);
  const [confirmDelete, setConfirmDelete] = useState(false);
  const [error, setError] = useState<string | null>(null);
  const errorRef = useRef<HTMLDivElement>(null);

  useEffect(() => {
    setSlug(category?.slug ?? '');
    setName(category?.name ?? '');
    setSortOrder(category?.sortOrder ?? 0);
    setActive(category?.active ?? true);
    setConfirmDelete(false);
    setError(null);
  }, [category, open]);

  useEffect(() => {
    if (error) {
      errorRef.current?.focus();
    }
  }, [error]);

  async function save() {
    if (busy) {
      return;
    }
    setBusy(true);
    setError(null);
    try {
      const saved = category
        ? await adminCategoriesApi.update(category.id, { name, sortOrder, active })
        : await adminCategoriesApi.create({ slug, name, sortOrder });
      onSaved(saved);
      onOpenChange(false);
    } catch (reason) {
      setError(isApiError(reason) ? reason.message : 'The category could not be saved.');
    } finally {
      setBusy(false);
    }
  }

  async function remove() {
    if (!category || busy) {
      return;
    }
    setBusy(true);
    setError(null);
    try {
      await adminCategoriesApi.remove(category.id);
      onDeleted(category.id);
      onOpenChange(false);
    } catch (reason) {
      setError(isApiError(reason) ? reason.message : 'The category could not be deleted.');
      setConfirmDelete(false);
    } finally {
      setBusy(false);
    }
  }

  return (
    <Dialog
      open={open}
      onOpenChange={(next) => {
        if (!busy) {
          onOpenChange(next);
        }
      }}
      title={category ? `Edit ${category.name}` : 'Create category'}
      description="Categories are flat and ordered by the sort value."
    >
      <form
        className="space-y-4"
        onSubmit={(event) => {
          event.preventDefault();
          void save();
        }}
      >
        {error ? (
          <div ref={errorRef} tabIndex={-1} className="focus-ring rounded-md">
            <Alert variant="danger" title="Category change failed">
              {error}
            </Alert>
          </div>
        ) : null}

        {category ? (
          <p className="text-sm text-text-muted">
            Slug <span className="font-mono">{category.slug}</span>
          </p>
        ) : (
          <label className="space-y-1 text-sm">
            <span className="font-medium">Slug</span>
            <Input
              value={slug}
              required
              pattern="[a-z0-9]+(-[a-z0-9]+)*"
              maxLength={60}
              onChange={(event) => setSlug(event.target.value)}
            />
          </label>
        )}

        <label className="space-y-1 text-sm">
          <span className="font-medium">Name</span>
          <Input value={name} required maxLength={80} onChange={(event) => setName(event.target.value)} />
        </label>

        <label className="space-y-1 text-sm">
          <span className="font-medium">Sort order</span>
          <Input
            type="number"
            min={0}
            max={10000}
            value={sortOrder}
            onChange={(event) => setSortOrder(Number(event.target.value))}
          />
        </label>

        {category ? (
          <label className="flex items-center gap-3 text-sm">
            <input
              type="checkbox"
              className="focus-ring h-5 w-5 rounded-sm border border-border-control"
              checked={active}
              onChange={(event) => setActive(event.target.checked)}
            />
            <span>Active</span>
          </label>
        ) : null}

        {confirmDelete ? (
          <Alert variant="warning" title={`Delete ${category?.name ?? 'category'}?`}>
            <p>This cannot be undone. Categories with listings cannot be deleted.</p>
            <div className="mt-3 flex flex-wrap gap-3">
              <Button variant="danger" busy={busy} onClick={() => void remove()}>
                Confirm delete
              </Button>
              <Button variant="secondary" onClick={() => setConfirmDelete(false)}>
                Cancel
              </Button>
            </div>
          </Alert>
        ) : null}

        <div className="flex flex-wrap justify-end gap-3">
          {category ? (
            <Button
              variant="danger"
              disabled={busy || confirmDelete}
              onClick={() => setConfirmDelete(true)}
            >
              Delete category
            </Button>
          ) : null}
          <Button type="submit" busy={busy} disabled={confirmDelete}>
            {category ? 'Save category' : 'Create category'}
          </Button>
        </div>
      </form>
    </Dialog>
  );
}
