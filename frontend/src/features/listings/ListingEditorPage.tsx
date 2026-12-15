import { useEffect, useMemo, useState } from 'react';
import { Link, useNavigate, useParams } from 'react-router-dom';
import { Alert } from '../../components/ui/Alert';
import { Button } from '../../components/ui/Button';
import { ConfirmDialog } from '../../components/ui/ConfirmDialog';
import { ErrorSummary, type ErrorSummaryItem } from '../../components/feedback/ErrorSummary';
import { FormField } from '../../components/ui/FormField';
import { Input } from '../../components/ui/Input';
import { Skeleton } from '../../components/ui/Skeleton';
import { formatMoneyMinor, isApiError } from '../../lib/errors';
import { ImageUploader } from './ImageUploader';
import { listingsApi } from './listingsApi';
import {
  buildDraft,
  CONDITIONS,
  EMPTY_LISTING,
  FIELD_IDS,
  formFromListing,
  serverErrorSummary,
  validateListing,
  type ListingFormValues,
} from './listingSchema';
import type { Category, ListingManageView } from './listingTypes';

const inputClass =
  'min-h-control w-full rounded-sm border border-border-control bg-surface px-3 py-2 text-base text-text focus-ring disabled:cursor-not-allowed disabled:bg-surface-muted';
const textareaClass =
  'min-h-32 w-full rounded-sm border border-border-control bg-surface px-3 py-2 text-base text-text focus-ring disabled:cursor-not-allowed disabled:bg-surface-muted';

function statusLabel(status: ListingManageView['status']): string {
  return status.charAt(0) + status.slice(1).toLowerCase();
}

function previewMoney(value: string, fallback: string): string {
  const amount = Number(value.replace(',', '.'));
  return Number.isFinite(amount) && value.trim() ? formatMoneyMinor(Math.round(amount * 100)) : fallback;
}

export function ListingEditorPage() {
  const { id } = useParams<{ id: string }>();
  const navigate = useNavigate();
  const [values, setValues] = useState<ListingFormValues>(EMPTY_LISTING);
  const [listing, setListing] = useState<ListingManageView | null>(null);
  const [categories, setCategories] = useState<Category[]>([]);
  const [loading, setLoading] = useState(Boolean(id));
  const [saving, setSaving] = useState(false);
  const [publishing, setPublishing] = useState(false);
  const [errors, setErrors] = useState<Record<string, string>>({});
  const [summary, setSummary] = useState<ErrorSummaryItem[]>([]);
  const [summaryMessage, setSummaryMessage] = useState<string | null>(null);
  const [error, setError] = useState<string | null>(null);
  const [statusMessage, setStatusMessage] = useState<string | null>(null);
  const [versionConflict, setVersionConflict] = useState(false);
  const [dirty, setDirty] = useState(false);
  const [confirm, setConfirm] = useState<'archive' | 'delete' | null>(null);
  const [pendingPath, setPendingPath] = useState<string | null>(null);

  const readOnly = listing !== null && !['DRAFT', 'ACTIVE'].includes(listing.status);
  const canPublish = listing === null || listing.status === 'DRAFT';

  useEffect(() => {
    let cancelled = false;
    listingsApi
      .categories()
      .then((result) => {
        if (!cancelled) {
          setCategories(result);
        }
      })
      .catch((reason: unknown) => {
        if (!cancelled) {
          setError(isApiError(reason) ? reason.message : 'Categories could not be loaded.');
        }
      });
    return () => {
      cancelled = true;
    };
  }, []);

  useEffect(() => {
    if (!id) {
      return;
    }
    let cancelled = false;
    setLoading(true);
    setError(null);
    listingsApi
      .manage(id)
      .then((result) => {
        if (!cancelled) {
          setListing(result);
          setValues(formFromListing(result));
          setDirty(false);
        }
      })
      .catch((reason: unknown) => {
        if (!cancelled) {
          setError(isApiError(reason) ? reason.message : 'The listing could not be loaded.');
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
  }, [id]);

  useEffect(() => {
    if (!dirty) {
      return;
    }
    const warn = (event: BeforeUnloadEvent) => {
      event.preventDefault();
      event.returnValue = '';
    };
    window.addEventListener('beforeunload', warn);
    return () => window.removeEventListener('beforeunload', warn);
  }, [dirty]);

  const primaryImage = useMemo(
    () => listing?.images.find((image) => image.primary) ?? listing?.images[0],
    [listing],
  );

  function leave(path: string) {
    if (dirty && !saving) {
      setPendingPath(path);
      return;
    }
    navigate(path);
  }

  function update(field: keyof ListingFormValues, value: string) {
    setValues((current) => ({ ...current, [field]: value }));
    setDirty(true);
    setStatusMessage(null);
    setErrors((current) => {
      const next = { ...current };
      delete next[FIELD_IDS[field as keyof typeof FIELD_IDS] ?? ''];
      return next;
    });
  }

  function applyApiError(reason: unknown, fallback: string) {
    if (isApiError(reason)) {
      const items = serverErrorSummary(reason);
      setSummary(items);
      setSummaryMessage(reason.message);
      setErrors(Object.fromEntries(items.map((item) => [item.fieldId, item.message])));
      setVersionConflict(reason.code === 'MARKETPLACE_VERSION_CONFLICT');
      setError(reason.message);
    } else {
      setError(fallback);
      setSummary([]);
      setSummaryMessage(fallback);
    }
  }

  async function persist(): Promise<ListingManageView | null> {
    const validation = validateListing(values);
    setErrors(validation.errors);
    setSummary(validation.summary);
    setSummaryMessage(validation.summary.length > 0 ? 'Check the highlighted fields and try again.' : null);
    if (validation.summary.length > 0) {
      return null;
    }
    setSaving(true);
    setError(null);
    setStatusMessage(null);
    setVersionConflict(false);
    try {
      const draft = buildDraft(values);
      const saved = listing
        ? await listingsApi.update(listing.id, listing.version, draft)
        : await listingsApi.create(draft);
      setListing(saved);
      setValues(formFromListing(saved));
      setDirty(false);
      setErrors({});
      setSummary([]);
      setSummaryMessage(null);
      setStatusMessage('Draft saved.');
      return saved;
    } catch (reason) {
      applyApiError(reason, 'The draft could not be saved.');
      return null;
    } finally {
      setSaving(false);
    }
  }

  async function publish() {
    const saved = await persist();
    if (!saved) {
      return;
    }
    setPublishing(true);
    setError(null);
    setStatusMessage(null);
    try {
      const active = await listingsApi.publish(saved.id, saved.version);
      setListing(active);
      setValues(formFromListing(active));
      setDirty(false);
      setStatusMessage('Listing published.');
      navigate('/sell');
    } catch (reason) {
      applyApiError(reason, 'The listing could not be published.');
    } finally {
      setPublishing(false);
    }
  }

  async function archive() {
    if (!listing) {
      return;
    }
    setSaving(true);
    setError(null);
    try {
      const archived = await listingsApi.archive(listing.id, listing.version);
      setListing(archived);
      setValues(formFromListing(archived));
      setDirty(false);
      setStatusMessage('Listing archived.');
      setConfirm(null);
    } catch (reason) {
      applyApiError(reason, 'The listing could not be archived.');
    } finally {
      setSaving(false);
    }
  }

  async function remove() {
    if (!listing) {
      return;
    }
    setSaving(true);
    setError(null);
    try {
      await listingsApi.remove(listing.id);
      setDirty(false);
      navigate('/sell');
    } catch (reason) {
      applyApiError(reason, 'The draft could not be deleted.');
    } finally {
      setSaving(false);
    }
  }

  if (loading) {
    return (
      <section className="space-y-3" aria-label="Loading listing editor">
        <Skeleton className="h-10 w-64" />
        <Skeleton className="h-96 w-full" />
      </section>
    );
  }

  if (error && !listing && id) {
    return (
      <section className="space-y-4">
        <h1>Edit a listing</h1>
        <Alert variant="danger" title="Listing unavailable">{error}</Alert>
        <Link to="/sell" className="text-primary underline underline-offset-2">Back to your listings</Link>
      </section>
    );
  }

  return (
    <section className="space-y-6">
      <header className="space-y-2">
        <nav aria-label="Breadcrumb" className="text-sm text-text-muted">
          <button
            type="button"
            className="text-primary underline underline-offset-2"
            onClick={() => leave('/sell')}
          >
            Seller workspace
          </button>
          <span aria-hidden="true"> / </span>
          <span>{id ? 'Edit listing' : 'New listing'}</span>
        </nav>
        <div className="flex flex-wrap items-center gap-3">
          <h1>{id ? 'Edit a listing' : 'Create a listing'}</h1>
          {listing ? (
            <span className="rounded-full border border-border px-3 py-1 text-xs font-semibold">
              {statusLabel(listing.status)}
            </span>
          ) : null}
        </div>
        {readOnly ? (
          <Alert variant="info" title="This listing is read-only">
            {listing?.status === 'SUSPENDED' && listing.suspendedReasonCode
              ? `Suspended: ${listing.suspendedReasonCode}`
              : 'Archived, sold and expired listings cannot be edited.'}
          </Alert>
        ) : null}
      </header>

      {versionConflict ? (
        <Alert variant="warning" title="This listing changed in another tab">
          <p>Your entered values are preserved. Reload to fetch the latest version before saving.</p>
          <Button className="mt-2" variant="secondary" onClick={() => window.location.reload()}>
            Reload listing
          </Button>
        </Alert>
      ) : null}

      {summaryMessage && !versionConflict ? (
        <ErrorSummary title="Check the listing" message={summaryMessage} items={summary} />
      ) : null}
      {error && !summaryMessage ? (
        <Alert variant="danger" title="Listing problem">{error}</Alert>
      ) : null}
      {statusMessage ? <p role="status" className="text-sm text-success">{statusMessage}</p> : null}

      <form
        className="grid gap-6 desktop:grid-cols-12"
        noValidate
        onSubmit={(event) => {
          event.preventDefault();
          void persist();
        }}
      >
        <div className="sticky top-0 z-20 -mx-4 border-b border-border bg-surface px-4 py-3 tablet:static tablet:order-last tablet:col-span-12 tablet:mx-0 tablet:border-0 tablet:bg-transparent tablet:px-0 tablet:py-0">
          <div className="flex flex-wrap gap-2">
            <Button type="submit" variant="secondary" busy={saving} disabled={readOnly || saving || publishing}>
              Save draft
            </Button>
            {canPublish ? (
              <Button variant="primary" busy={publishing} disabled={readOnly || saving} onClick={() => void publish()}>
                Publish listing
              </Button>
            ) : null}
          </div>
        </div>

        <div className="space-y-6 desktop:col-span-7">
          <div className="space-y-4 rounded-md border border-border bg-surface p-4">
            <FormField id={FIELD_IDS.title} label="Title" required error={errors[FIELD_IDS.title]}>
              <Input
                id={FIELD_IDS.title}
                value={values.title}
                maxLength={120}
                disabled={readOnly}
                invalid={Boolean(errors[FIELD_IDS.title])}
                onChange={(event) => update('title', event.target.value)}
              />
            </FormField>
            <p className="text-right text-xs text-text-muted">{values.title.length}/120</p>

            <FormField id={FIELD_IDS.description} label="Description" required error={errors[FIELD_IDS.description]}>
              <textarea
                id={FIELD_IDS.description}
                className={textareaClass}
                value={values.description}
                maxLength={4000}
                disabled={readOnly}
                aria-invalid={Boolean(errors[FIELD_IDS.description]) || undefined}
                onChange={(event) => update('description', event.target.value)}
              />
            </FormField>
            <p className="text-right text-xs text-text-muted">{values.description.length}/4000</p>

            <FormField id={FIELD_IDS.categoryId} label="Category" required error={errors[FIELD_IDS.categoryId]}>
              <select
                id={FIELD_IDS.categoryId}
                className={inputClass}
                value={values.categoryId}
                disabled={readOnly}
                aria-invalid={Boolean(errors[FIELD_IDS.categoryId]) || undefined}
                onChange={(event) => update('categoryId', event.target.value)}
              >
                <option value="">Choose a category</option>
                {categories.map((category) => (
                  <option key={category.id} value={category.id}>{category.name}</option>
                ))}
              </select>
            </FormField>

            <fieldset id={FIELD_IDS.condition} tabIndex={-1} className="space-y-2">
              <legend className="text-sm font-medium">Condition</legend>
              <div className="flex flex-wrap gap-3">
                {CONDITIONS.map((condition) => (
                  <label key={condition.value} className="flex min-h-control items-center gap-2 text-sm">
                    <input
                      type="radio"
                      name="condition"
                      value={condition.value}
                      checked={values.condition === condition.value}
                      disabled={readOnly}
                      onChange={(event) => update('condition', event.target.value)}
                    />
                    {condition.label}
                  </label>
                ))}
              </div>
              {errors[FIELD_IDS.condition] ? (
                <p className="text-sm font-medium text-danger">{errors[FIELD_IDS.condition]}</p>
              ) : null}
            </fieldset>

            <fieldset id={FIELD_IDS.saleMode} tabIndex={-1} className="space-y-2">
              <legend className="text-sm font-medium">Sale mode</legend>
              <div className="flex flex-wrap gap-3">
                <label className="flex min-h-control items-center gap-2 text-sm">
                  <input
                    type="radio"
                    name="saleMode"
                    value="FIXED_PRICE"
                    checked={values.saleMode === 'FIXED_PRICE'}
                    disabled={readOnly}
                    onChange={(event) => update('saleMode', event.target.value)}
                  />
                  Fixed price
                </label>
                <label className="flex min-h-control items-center gap-2 text-sm">
                  <input
                    type="radio"
                    name="saleMode"
                    value="AUCTION"
                    checked={values.saleMode === 'AUCTION'}
                    disabled={readOnly}
                    onChange={(event) => update('saleMode', event.target.value)}
                  />
                  Auction
                </label>
              </div>
              {errors[FIELD_IDS.saleMode] ? (
                <p className="text-sm font-medium text-danger">{errors[FIELD_IDS.saleMode]}</p>
              ) : null}
            </fieldset>

            {values.saleMode === 'FIXED_PRICE' ? (
              <FormField id={FIELD_IDS.price} label="Price (EUR)" required error={errors[FIELD_IDS.price]}>
                <Input
                  id={FIELD_IDS.price}
                  inputMode="decimal"
                  value={values.price}
                  disabled={readOnly}
                  invalid={Boolean(errors[FIELD_IDS.price])}
                  onChange={(event) => update('price', event.target.value)}
                />
              </FormField>
            ) : (
              <div className="grid gap-4 tablet:grid-cols-2">
                <FormField id={FIELD_IDS.auctionStart} label="Start price (EUR)" required error={errors[FIELD_IDS.auctionStart]}>
                  <Input id={FIELD_IDS.auctionStart} inputMode="decimal" value={values.auctionStart} disabled={readOnly}
                    invalid={Boolean(errors[FIELD_IDS.auctionStart])}
                    onChange={(event) => update('auctionStart', event.target.value)} />
                </FormField>
                <FormField id={FIELD_IDS.auctionIncrement} label="Minimum increment (EUR)" required error={errors[FIELD_IDS.auctionIncrement]}>
                  <Input id={FIELD_IDS.auctionIncrement} inputMode="decimal" value={values.auctionIncrement} disabled={readOnly}
                    invalid={Boolean(errors[FIELD_IDS.auctionIncrement])}
                    onChange={(event) => update('auctionIncrement', event.target.value)} />
                </FormField>
                <FormField id={FIELD_IDS.auctionReserve} label="Reserve price (EUR)" optional error={errors[FIELD_IDS.auctionReserve]}>
                  <Input id={FIELD_IDS.auctionReserve} inputMode="decimal" value={values.auctionReserve} disabled={readOnly}
                    invalid={Boolean(errors[FIELD_IDS.auctionReserve])}
                    onChange={(event) => update('auctionReserve', event.target.value)} />
                </FormField>
                <FormField id={FIELD_IDS.auctionBuyNow} label="Buy-now price (EUR)" optional error={errors[FIELD_IDS.auctionBuyNow]}>
                  <Input id={FIELD_IDS.auctionBuyNow} inputMode="decimal" value={values.auctionBuyNow} disabled={readOnly}
                    invalid={Boolean(errors[FIELD_IDS.auctionBuyNow])}
                    onChange={(event) => update('auctionBuyNow', event.target.value)} />
                </FormField>
                <FormField id={FIELD_IDS.auctionEndsAt} label="Auction ends" required error={errors[FIELD_IDS.auctionEndsAt]}>
                  <Input id={FIELD_IDS.auctionEndsAt} type="datetime-local" value={values.auctionEndsAt} disabled={readOnly}
                    invalid={Boolean(errors[FIELD_IDS.auctionEndsAt])}
                    onChange={(event) => update('auctionEndsAt', event.target.value)} />
                </FormField>
              </div>
            )}
          </div>

          <ImageUploader
            listing={listing}
            disabled={readOnly || saving}
            onUpdated={(updated) => {
              setListing(updated);
              setStatusMessage('Images updated.');
            }}
          />
        </div>

        <aside className="space-y-4 desktop:col-span-5">
          <div className="rounded-md border border-border bg-surface p-4">
            <h2 className="text-lg font-semibold">Preview</h2>
            {primaryImage ? (
              <img
                src={primaryImage.previewUrl}
                alt="Primary listing preview"
                className="mt-3 aspect-[4/3] w-full rounded-sm bg-surface-muted object-contain"
              />
            ) : (
              <div className="mt-3 flex aspect-[4/3] items-center justify-center rounded-sm bg-surface-muted text-sm text-text-muted">
                No image yet
              </div>
            )}
            <h3 className="mt-4 break-words text-xl font-semibold">{values.title || 'Your listing title'}</h3>
            <p className="mt-1 text-sm text-text-muted">
              {categories.find((category) => category.id === values.categoryId)?.name ?? 'Category'}
            </p>
            <p className="mt-3 text-lg font-semibold">
              {values.saleMode === 'FIXED_PRICE'
                ? previewMoney(values.price, 'Set a price')
                : values.auctionStart
                  ? `Auction from ${previewMoney(values.auctionStart, 'Set auction terms')}`
                  : 'Set auction terms'}
            </p>
            <p className="mt-3 line-clamp-4 whitespace-pre-line text-sm text-text-muted">
              {values.description || 'Your description will appear here.'}
            </p>
          </div>
        </aside>

      </form>

      {listing?.status === 'ACTIVE' || listing?.status === 'DRAFT' ? (
        <div className="flex flex-wrap gap-2">
          {listing.status === 'ACTIVE' ? (
            <Button variant="danger" disabled={saving || publishing} onClick={() => setConfirm('archive')}>
              Archive listing
            </Button>
          ) : null}
          {listing.status === 'DRAFT' ? (
            <Button variant="danger" disabled={saving || publishing} onClick={() => setConfirm('delete')}>
              Delete draft
            </Button>
          ) : null}
        </div>
      ) : null}

      <ConfirmDialog
        open={confirm === 'archive'}
        onOpenChange={(open) => !open && setConfirm(null)}
        title="Archive this listing?"
        description="The listing will disappear from the catalog and cannot be republished."
        confirmLabel="Archive listing"
        destructive
        busy={saving}
        onConfirm={() => void archive()}
      />
      <ConfirmDialog
        open={confirm === 'delete'}
        onOpenChange={(open) => !open && setConfirm(null)}
        title="Delete this draft?"
        description="The draft and its images will be removed permanently."
        confirmLabel="Delete draft"
        destructive
        busy={saving}
        onConfirm={() => void remove()}
      />
      <ConfirmDialog
        open={pendingPath !== null}
        onOpenChange={(open) => {
          if (!open) {
            setPendingPath(null);
          }
        }}
        title="Discard unsaved changes?"
        description="Your changes have not been saved."
        confirmLabel="Discard changes"
        destructive
        onConfirm={() => {
          const path = pendingPath ?? '/sell';
          setDirty(false);
          setPendingPath(null);
          navigate(path);
        }}
      />
    </section>
  );
}
