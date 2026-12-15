import { useEffect, useState } from 'react';
import { Alert } from '../../components/ui/Alert';
import { Button } from '../../components/ui/Button';
import { EmptyState } from '../../components/ui/EmptyState';
import { Skeleton } from '../../components/ui/Skeleton';
import { isApiError } from '../../lib/errors';
import { adminCategoriesApi, type Category } from './adminCategoriesApi';
import { CategoryEditor } from './CategoryEditor';

export function CategoryListPage() {
  const [categories, setCategories] = useState<Category[]>([]);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState<string | null>(null);
  const [editing, setEditing] = useState<Category | null>(null);
  const [editorOpen, setEditorOpen] = useState(false);

  useEffect(() => {
    let cancelled = false;
    adminCategoriesApi
      .list()
      .then((result) => {
        if (!cancelled) {
          setCategories(result);
        }
      })
      .catch((reason: unknown) => {
        if (!cancelled) {
          setError(isApiError(reason) ? reason.message : 'The category list could not be loaded.');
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

  function saved(category: Category) {
    setCategories((current) => {
      const exists = current.some((item) => item.id === category.id);
      return exists ? current.map((item) => (item.id === category.id ? category : item)) : [...current, category];
    });
  }

  function removed(id: string) {
    setCategories((current) => current.filter((item) => item.id !== id));
  }

  return (
    <section className="space-y-6">
      <header className="flex flex-wrap items-start justify-between gap-3">
        <div className="space-y-2">
          <h1>Categories</h1>
          <p className="text-text-muted">Create, rename, reorder and deactivate catalog categories.</p>
        </div>
        <Button
          onClick={() => {
            setEditing(null);
            setEditorOpen(true);
          }}
        >
          New category
        </Button>
      </header>

      {error ? (
        <Alert variant="danger" title="Category list unavailable">
          {error}
        </Alert>
      ) : null}

      {loading ? (
        <div className="space-y-2" aria-label="Loading categories">
          <Skeleton className="h-10 w-full" />
          <Skeleton className="h-10 w-full" />
        </div>
      ) : categories.length === 0 ? (
        <EmptyState
          title="No categories yet"
          description="Create the first category so sellers can publish listings."
          action={<Button onClick={() => setEditorOpen(true)}>New category</Button>}
        />
      ) : (
        <>
          <div className="hidden tablet:block">
            <table className="w-full border-collapse text-left text-sm">
              <caption className="sr-only">Categories with slug, order and active state</caption>
              <thead>
                <tr className="border-b border-border">
                  <th scope="col" className="px-3 py-2">Name</th>
                  <th scope="col" className="px-3 py-2">Slug</th>
                  <th scope="col" className="px-3 py-2">Sort order</th>
                  <th scope="col" className="px-3 py-2">Active</th>
                  <th scope="col" className="px-3 py-2">Actions</th>
                </tr>
              </thead>
              <tbody>
                {categories.map((category) => (
                  <tr key={category.id} className="border-b border-border">
                    <td className="px-3 py-3">{category.name}</td>
                    <td className="px-3 py-3 font-mono text-xs">{category.slug}</td>
                    <td className="px-3 py-3">{category.sortOrder}</td>
                    <td className="px-3 py-3">{category.active ? 'Active' : 'Inactive'}</td>
                    <td className="px-3 py-3">
                      <Button
                        variant="secondary"
                        onClick={() => {
                          setEditing(category);
                          setEditorOpen(true);
                        }}
                      >
                        Edit {category.name}
                      </Button>
                    </td>
                  </tr>
                ))}
              </tbody>
            </table>
          </div>

          <ul className="grid gap-3 tablet:hidden">
            {categories.map((category) => (
              <li key={category.id} className="rounded-md border border-border bg-surface p-4">
                <p className="font-semibold">{category.name}</p>
                <p className="font-mono text-xs text-text-muted">{category.slug}</p>
                <p className="mt-2 text-sm text-text-muted">
                  Order {category.sortOrder} · {category.active ? 'Active' : 'Inactive'}
                </p>
                <Button
                  variant="secondary"
                  className="mt-3"
                  onClick={() => {
                    setEditing(category);
                    setEditorOpen(true);
                  }}
                >
                  Edit {category.name}
                </Button>
              </li>
            ))}
          </ul>
        </>
      )}

      <CategoryEditor
        category={editing}
        open={editorOpen}
        onOpenChange={(open) => {
          setEditorOpen(open);
          if (!open) {
            setEditing(null);
          }
        }}
        onSaved={saved}
        onDeleted={removed}
      />
    </section>
  );
}
