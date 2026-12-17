import { useEffect, useRef, useState } from 'react';
import { useNavigate, useParams } from 'react-router-dom';
import { Alert } from '../../components/ui/Alert';
import { AppLink } from '../../components/ui/AppLink';
import { Button } from '../../components/ui/Button';
import { FormField, fieldDescriptionIds } from '../../components/ui/FormField';
import { Input } from '../../components/ui/Input';
import { Skeleton } from '../../components/ui/Skeleton';
import { NoAccessPage } from '../../components/pages/NoAccessPage';
import { useToast } from '../../components/feedback/Toast';
import { isApiError } from '../../lib/errors';
import { bannersApi } from './bannersApi';
import { BANNER_SLOTS, type BannerAdminView, type BannerSlotName } from './bannerTypes';
import {
  BANNER_FIELD_IDS,
  buildBannerInput,
  emptyBannerForm,
  errorSummary,
  formFromBanner,
  serverViolationsToErrors,
  validateBannerForm,
  type BannerErrors,
  type BannerFormValues,
} from './bannerSchema';
import { BannerImageUploader } from './BannerImageUploader';
import { BannerPreview } from './BannerPreview';

const SELECT_CLASSES =
  'min-h-control w-full rounded-sm border border-border-control bg-surface px-3 py-2 text-base text-text focus-ring';

const TEXTAREA_CLASSES =
  'min-h-control w-full rounded-sm border border-border-control bg-surface px-3 py-2 text-base text-text focus-ring';

export function BannerEditorPage() {
  const { id } = useParams<{ id: string }>();
  const editing = Boolean(id);
  const navigate = useNavigate();
  const { showToast } = useToast();
  const summaryRef = useRef<HTMLDivElement>(null);
  const previewUrlRef = useRef<string | null>(null);

  const [banner, setBanner] = useState<BannerAdminView | null>(null);
  const [values, setValues] = useState<BannerFormValues>(() => emptyBannerForm());
  const [previewUrl, setPreviewUrl] = useState<string | null>(null);
  const [loading, setLoading] = useState(editing);
  const [loadError, setLoadError] = useState<unknown>(null);
  const [errors, setErrors] = useState<BannerErrors>({});
  const [saveError, setSaveError] = useState<unknown>(null);
  const [conflict, setConflict] = useState(false);
  const [forbidden, setForbidden] = useState(false);
  const [notFound, setNotFound] = useState(false);
  const [saving, setSaving] = useState(false);
  const [reloadToken, setReloadToken] = useState(0);

  useEffect(() => {
    if (!id) {
      return;
    }
    let cancelled = false;
    setLoading(true);
    setLoadError(null);
    bannersApi
      .get(id)
      .then((loaded) => {
        if (cancelled) {
          return;
        }
        setBanner(loaded);
        setValues(formFromBanner(loaded));
        setPreviewUrl(loaded.imageUrl);
      })
      .catch((reason: unknown) => {
        if (!cancelled) {
          setLoadError(reason);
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
  }, [id, reloadToken]);

  useEffect(() => {
    return () => {
      if (previewUrlRef.current?.startsWith('blob:')) {
        URL.revokeObjectURL(previewUrlRef.current);
      }
    };
  }, []);

  function update<K extends keyof BannerFormValues>(field: K, value: BannerFormValues[K]) {
    setValues((current) => ({ ...current, [field]: value }));
    setErrors((current) => ({ ...current, [field]: undefined }));
  }

  function handleUploaded(mediaId: string, blobUrl: string | null) {
    if (previewUrlRef.current?.startsWith('blob:')) {
      URL.revokeObjectURL(previewUrlRef.current);
    }
    previewUrlRef.current = blobUrl;
    setPreviewUrl(blobUrl);
    update('mediaId', mediaId);
  }

  const summary = errorSummary(errors);

  useEffect(() => {
    if (summary.length > 0) {
      summaryRef.current?.focus();
    }
  }, [errors, summary.length]);

  async function submit() {
    if (saving) {
      return;
    }
    setSaveError(null);
    setConflict(false);
    const clientErrors = validateBannerForm(values);
    setErrors(clientErrors);
    if (Object.keys(clientErrors).length > 0) {
      return;
    }
    setSaving(true);
    try {
      const input = buildBannerInput(values, banner?.version);
      const saved = editing && banner
        ? await bannersApi.update(banner.id, banner.version, input)
        : await bannersApi.create(input);
      showToast({ title: editing ? 'Banner saved' : 'Banner created', description: saved.title });
      navigate('/admin/banners');
    } catch (reason: unknown) {
      if (isApiError(reason)) {
        if (reason.status === 403) {
          setForbidden(true);
          return;
        }
        if (reason.status === 404) {
          setNotFound(true);
          return;
        }
        if (reason.status === 409) {
          setConflict(true);
          setSaveError(reason);
          return;
        }
        if (reason.code === 'MARKETPLACE_VALIDATION_FAILED' && reason.violations.length > 0) {
          const mapped = serverViolationsToErrors(reason.violations);
          setErrors(mapped);
        }
      }
      setSaveError(reason);
    } finally {
      setSaving(false);
    }
  }

  if (forbidden) {
    return <NoAccessPage />;
  }

  return (
    <section className="space-y-6">
      <div className="flex flex-wrap items-center gap-2 text-sm">
        <AppLink to="/admin/banners" className="focus-ring rounded-sm">
          Back to banners
        </AppLink>
      </div>
      <div>
        <h1>{editing ? 'Edit banner' : 'New banner'}</h1>
        <p className="mt-1 text-sm text-text-muted">
          Banners serve only inside their window. Lower priority values appear first.
        </p>
      </div>

      {notFound ? (
        <Alert
          variant="warning"
          title="Banner not available"
          action={
            <AppLink to="/admin/banners" className="font-medium underline underline-offset-2">
              Back to banners
            </AppLink>
          }
        >
          This banner no longer exists. It may have been deleted.
        </Alert>
      ) : null}

      {loading ? (
        <div className="space-y-3">
          <Skeleton className="h-10 w-1/2" label="Loading banner" />
          <Skeleton className="h-64 w-full" />
        </div>
      ) : loadError && !isApiError(loadError) ? (
        <Alert
          variant="danger"
          title="Banner unavailable"
          action={
            <Button variant="secondary" onClick={() => setReloadToken((value) => value + 1)}>
              Try again
            </Button>
          }
        >
          {isApiError(loadError) ? loadError.message : 'The banner could not be loaded.'}
        </Alert>
      ) : isApiError(loadError) && loadError.status === 403 ? (
        <NoAccessPage />
      ) : isApiError(loadError) && loadError.status === 404 ? (
        <Alert variant="warning" title="Banner not available">
          This banner no longer exists. It may have been deleted.
        </Alert>
      ) : loadError ? (
        <Alert
          variant="danger"
          title="Banner unavailable"
          action={
            <Button variant="secondary" onClick={() => setReloadToken((value) => value + 1)}>
              Try again
            </Button>
          }
        >
          {isApiError(loadError) ? loadError.message : 'The banner could not be loaded.'}
        </Alert>
      ) : (
        <div className="grid gap-6 desktop:grid-cols-[minmax(0,1fr)_minmax(20rem,0.55fr)]">
          <form
            className="space-y-4"
            noValidate
            onSubmit={(event) => {
              event.preventDefault();
              void submit();
            }}
          >
            {summary.length > 0 ? (
              <div ref={summaryRef} tabIndex={-1} className="focus-ring rounded-md">
                <Alert variant="danger" title="Check the highlighted fields">
                  <ul className="list-disc space-y-1 pl-5">
                    {summary.map((item) => (
                      <li key={item.field}>
                        <a
                          href={`#${BANNER_FIELD_IDS[item.field]}`}
                          className="underline underline-offset-2"
                        >
                          {item.message}
                        </a>
                      </li>
                    ))}
                  </ul>
                </Alert>
              </div>
            ) : null}

            {conflict ? (
              <Alert
                variant="warning"
                title="This banner changed in another session"
                action={
                  <Button
                    variant="secondary"
                    onClick={() => {
                      setConflict(false);
                      setReloadToken((value) => value + 1);
                    }}
                  >
                    Reload banner
                  </Button>
                }
              >
                Your entries are preserved. Reload to see the latest version, then apply your changes
                again.
              </Alert>
            ) : null}

            {saveError && !conflict ? (
              <Alert variant="danger" title="Banner could not be saved">
                {isApiError(saveError) ? saveError.message : 'Try again.'}
                {isApiError(saveError) && saveError.correlationId ? (
                  <span className="mt-1 block font-mono text-xs">
                    Correlation id: {saveError.correlationId}
                  </span>
                ) : null}
              </Alert>
            ) : null}

            <FormField
              id="banner-title"
              label="Title"
              required
              error={errors.title}
              help="Shown in admin lists and used as the banner name."
            >
              <Input
                id="banner-title"
                value={values.title}
                maxLength={120}
                invalid={Boolean(errors.title)}
                aria-describedby={fieldDescriptionIds('banner-title', {
                  help: 'Shown in admin lists and used as the banner name.',
                  error: errors.title,
                })}
                onChange={(event) => update('title', event.target.value)}
              />
            </FormField>

            <FormField
              id="banner-image"
              label="Banner image"
              required
              error={errors.mediaId}
              help="JPEG, PNG or WebP between 400×400 and 6000×6000 pixels."
            >
              <BannerImageUploader
                mediaId={values.mediaId}
                onUploaded={handleUploaded}
                invalid={Boolean(errors.mediaId)}
                describedBy={fieldDescriptionIds('banner-image', {
                  help: 'JPEG, PNG or WebP between 400×400 and 6000×6000 pixels.',
                  error: errors.mediaId,
                })}
              />
            </FormField>

            <FormField
              id="banner-alt"
              label="Alt text"
              required
              error={errors.altText}
              help="Alt text describes the campaign for screen-reader users. Use 5–200 characters."
            >
              <textarea
                id="banner-alt"
                value={values.altText}
                maxLength={200}
                rows={2}
                aria-invalid={Boolean(errors.altText) || undefined}
                aria-describedby={fieldDescriptionIds('banner-alt', {
                  help: 'Alt text describes the campaign for screen-reader users. Use 5–200 characters.',
                  error: errors.altText,
                })}
                className={TEXTAREA_CLASSES}
                onChange={(event) => update('altText', event.target.value)}
              />
            </FormField>

            <FormField
              id="banner-target"
              label="Target URL"
              required
              error={errors.targetUrl}
              help="Absolute https address opened when the banner is clicked."
            >
              <Input
                id="banner-target"
                type="url"
                value={values.targetUrl}
                maxLength={2048}
                placeholder="https://example.com/sale"
                invalid={Boolean(errors.targetUrl)}
                aria-describedby={fieldDescriptionIds('banner-target', {
                  help: 'Absolute https address opened when the banner is clicked.',
                  error: errors.targetUrl,
                })}
                onChange={(event) => update('targetUrl', event.target.value)}
              />
            </FormField>

            <FormField id="banner-slot" label="Slot" required error={errors.slot}>
              <select
                id="banner-slot"
                value={values.slot}
                aria-invalid={Boolean(errors.slot) || undefined}
                className={SELECT_CLASSES}
                onChange={(event) => update('slot', event.target.value as BannerSlotName)}
              >
                {BANNER_SLOTS.map((slot) => (
                  <option key={slot.value} value={slot.value}>
                    {slot.label}
                  </option>
                ))}
              </select>
            </FormField>

            <div className="grid gap-4 tablet:grid-cols-2">
              <FormField id="banner-starts" label="Starts at" required error={errors.startsAt}>
                <Input
                  id="banner-starts"
                  type="datetime-local"
                  value={values.startsAt}
                  invalid={Boolean(errors.startsAt)}
                  onChange={(event) => update('startsAt', event.target.value)}
                />
              </FormField>
              <FormField id="banner-ends" label="Ends at" required error={errors.endsAt}>
                <Input
                  id="banner-ends"
                  type="datetime-local"
                  value={values.endsAt}
                  invalid={Boolean(errors.endsAt)}
                  onChange={(event) => update('endsAt', event.target.value)}
                />
              </FormField>
            </div>

            <div className="grid gap-4 tablet:grid-cols-2">
              <FormField id="banner-priority" label="Priority" error={errors.priority} help="Lower values serve first.">
                <Input
                  id="banner-priority"
                  type="number"
                  value={values.priority}
                  invalid={Boolean(errors.priority)}
                  onChange={(event) => update('priority', event.target.value)}
                />
              </FormField>
              <FormField
                id="banner-max-clicks"
                label="Max clicks"
                optional
                error={errors.maxClicks}
                help="Leave empty for no cap. After the click cap is reached the banner stops showing."
              >
                <Input
                  id="banner-max-clicks"
                  type="number"
                  min={1}
                  value={values.maxClicks}
                  invalid={Boolean(errors.maxClicks)}
                  onChange={(event) => update('maxClicks', event.target.value)}
                />
              </FormField>
            </div>

            <label className="flex items-center gap-3 text-sm">
              <input
                id="banner-active"
                type="checkbox"
                className="focus-ring h-5 w-5 rounded-sm border border-border-control"
                checked={values.active}
                onChange={(event) => update('active', event.target.checked)}
              />
              <span>Active</span>
            </label>

            <div className="flex flex-wrap justify-end gap-3">
              <Button variant="secondary" type="button" onClick={() => navigate('/admin/banners')}>
                Cancel
              </Button>
              <Button type="submit" busy={saving}>
                {editing ? 'Save banner' : 'Create banner'}
              </Button>
            </div>
          </form>

          <BannerPreview values={values} previewUrl={previewUrl} />
        </div>
      )}
    </section>
  );
}
