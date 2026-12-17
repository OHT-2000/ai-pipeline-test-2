import { useEffect, useRef, useState, type FormEvent } from 'react';
import { useParams } from 'react-router-dom';
import { Alert } from '../../components/ui/Alert';
import { AppLink } from '../../components/ui/AppLink';
import { Button } from '../../components/ui/Button';
import { FormField, fieldDescriptionIds } from '../../components/ui/FormField';
import { Skeleton } from '../../components/ui/Skeleton';
import { ErrorSummary } from '../../components/feedback/ErrorSummary';
import { useAuth } from '../../lib/auth';
import { isApiError } from '../../lib/errors';
import { catalogApi } from '../catalog/catalogApi';
import type { CatalogDetail } from '../catalog/catalogTypes';
import { REASON_OPTIONS, type ReasonCode } from '../moderation/moderationTypes';
import { reportsApi } from './reportsApi';

export const REPORT_DETAILS_MAX_LENGTH = 1000;

/**
 * Report form route `/listings/:id/report` (FR-1008, AC-189). Only authenticated non-owners see the
 * form; anonymous visitors are redirected by the route guard and owners see an explanation instead.
 */
export function ReportListingPage() {
  const { id } = useParams<{ id: string }>();
  const { user } = useAuth();
  const [detail, setDetail] = useState<CatalogDetail | null>(null);
  const [loading, setLoading] = useState(true);
  const [loadError, setLoadError] = useState<unknown>(null);
  const [reasonCode, setReasonCode] = useState<ReasonCode | ''>('');
  const [details, setDetails] = useState('');
  const [fieldErrors, setFieldErrors] = useState<{ reasonCode?: string; details?: string }>({});
  const [formError, setFormError] = useState<unknown>(null);
  const [submitting, setSubmitting] = useState(false);
  const formSummaryRef = useRef<HTMLDivElement>(null);
  const [created, setCreated] = useState<{ id: string; status: string } | null>(null);
  const summaryRef = useRef<HTMLDivElement>(null);

  useEffect(() => {
    if (!id) {
      setLoading(false);
      return;
    }
    let cancelled = false;
    setLoading(true);
    setLoadError(null);
    catalogApi
      .detail(id)
      .then((result) => {
        if (!cancelled) {
          setDetail(result);
        }
      })
      .catch((reason: unknown) => {
        if (!cancelled) {
          setDetail(null);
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
  }, [id]);

  const isOwner = Boolean(detail && user && detail.seller.id === user.id);

  async function submit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    if (!id || submitting) {
      return;
    }
    const errors: { reasonCode?: string; details?: string } = {};
    if (!reasonCode) {
      errors.reasonCode = 'Choose a reason for the report.';
    }
    if (details.trim().length > REPORT_DETAILS_MAX_LENGTH) {
      errors.details = `Details must be ${REPORT_DETAILS_MAX_LENGTH} characters or fewer.`;
    }
    setFieldErrors(errors);
    setFormError(null);
    if (Object.keys(errors).length > 0) {
      window.setTimeout(() => formSummaryRef.current?.focus(), 0);
      return;
    }
    setSubmitting(true);
    try {
      const report = await reportsApi.create({ listingId: id, reasonCode, details });
      setCreated({ id: report.id, status: report.status });
      window.setTimeout(() => summaryRef.current?.focus(), 0);
    } catch (reason: unknown) {
      setFormError(reason);
    } finally {
      setSubmitting(false);
    }
  }

  const formErrorItems =
    isApiError(formError) && formError.violations.length > 0
      ? formError.violations.map((violation) => ({
          fieldId: violation.field === 'details' ? 'report-details' : 'report-reason',
          message: violation.message,
        }))
      : [];

  return (
    <section className="mx-auto max-w-2xl space-y-6">
      <header className="space-y-2">
        <h1>Report a listing</h1>
        <p className="text-text-muted">
          Tell the moderation team why this listing should be reviewed. Reports are only visible to
          moderators.
        </p>
      </header>

      {loading ? (
        <div className="space-y-2" aria-label="Loading listing">
          <Skeleton className="h-6 w-2/3" />
          <Skeleton className="h-32 w-full" />
        </div>
      ) : null}

      {!loading && loadError ? (
        <Alert variant="danger" title="This listing is not available">
          <p>{isApiError(loadError) ? loadError.message : 'The listing could not be loaded.'}</p>
          <p className="mt-2">
            <AppLink to="/catalog" className="font-medium text-text underline">
              Back to the catalog
            </AppLink>
          </p>
        </Alert>
      ) : null}

      {!loading && !loadError && isOwner ? (
        <Alert variant="info" title="You cannot report your own listing">
          <p>
            You own this listing, so it cannot be reported. If something needs changing, edit it from
            your seller workspace.
          </p>
          <p className="mt-2">
            <AppLink to={`/listings/${id}`} className="font-medium text-text underline">
              Back to the listing
            </AppLink>
          </p>
        </Alert>
      ) : null}

      {!loading && !loadError && !isOwner && created ? (
        <div ref={summaryRef} tabIndex={-1} className="focus-ring rounded-md">
          <Alert variant="success" title="Report received">
            <p>
              Your report is <strong>{created.status}</strong> and moderators will review it. Reference:{' '}
              <span className="font-mono text-sm">{created.id}</span>
            </p>
            <p className="mt-2">
              <AppLink to={`/listings/${id}`} className="font-medium underline">
                Back to the listing
              </AppLink>
            </p>
          </Alert>
        </div>
      ) : null}

      {!loading && !loadError && !isOwner && !created && detail ? (
        <form className="space-y-4" onSubmit={(event) => void submit(event)} noValidate>
          <p className="text-sm text-text-muted">
            Listing: <span className="font-medium text-text">{detail.title}</span>
          </p>

          {formError ? (
            <ErrorSummary
              title="The report could not be submitted"
              message={isApiError(formError) ? formError.message : 'Something went wrong. Try again.'}
              correlationId={isApiError(formError) ? formError.correlationId : undefined}
              items={formErrorItems}
            />
          ) : null}

          {Object.keys(fieldErrors).length > 0 ? (
            <div ref={formSummaryRef} tabIndex={-1} className="focus-ring rounded-md">
              <ErrorSummary
                title="Check the report form"
                message={`${Object.keys(fieldErrors).length} field${
                  Object.keys(fieldErrors).length === 1 ? '' : 's'
                } need your attention.`}
                items={[
                  fieldErrors.reasonCode
                    ? { fieldId: 'report-reason', message: fieldErrors.reasonCode }
                    : null,
                  fieldErrors.details
                    ? { fieldId: 'report-details', message: fieldErrors.details }
                    : null,
                ].filter((item): item is { fieldId: string; message: string } => item !== null)}
              />
            </div>
          ) : null}

          <FormField
            id="report-reason"
            label="Reason"
            required
            error={fieldErrors.reasonCode}
            help="Choose the reason that best describes the problem."
          >
            <select
              id="report-reason"
              className="focus-ring min-h-control w-full rounded-sm border border-border-control bg-surface px-3 text-base"
              value={reasonCode}
              aria-invalid={fieldErrors.reasonCode ? true : undefined}
              aria-describedby={fieldDescriptionIds('report-reason', {
                help: 'Choose the reason that best describes the problem.',
                error: fieldErrors.reasonCode,
              })}
              onChange={(event) => setReasonCode(event.target.value as ReasonCode | '')}
            >
              <option value="">Select a reason</option>
              {REASON_OPTIONS.map((option) => (
                <option key={option.value} value={option.value}>
                  {option.label}
                </option>
              ))}
            </select>
          </FormField>

          <FormField
            id="report-details"
            label="Details"
            optional
            error={fieldErrors.details}
            help={`Optional. Up to ${REPORT_DETAILS_MAX_LENGTH} characters.`}
          >
            <textarea
              id="report-details"
              className="focus-ring min-h-24 w-full rounded-sm border border-border-control bg-surface px-3 py-2 text-base"
              value={details}
              rows={5}
              aria-invalid={fieldErrors.details ? true : undefined}
              aria-describedby={fieldDescriptionIds('report-details', {
                help: `Optional. Up to ${REPORT_DETAILS_MAX_LENGTH} characters.`,
                error: fieldErrors.details,
              })}
              onChange={(event) => setDetails(event.target.value)}
            />
          </FormField>
          <p className="text-sm text-text-muted">
            {details.trim().length} of {REPORT_DETAILS_MAX_LENGTH} characters
          </p>

          <div className="flex flex-wrap items-center gap-3">
            <Button type="submit" busy={submitting}>
              Submit report
            </Button>
            <AppLink
              to={`/listings/${id}`}
              className="focus-ring inline-flex min-h-control items-center rounded-sm px-4 text-sm font-medium text-primary underline underline-offset-2"
            >
              Cancel
            </AppLink>
          </div>
        </form>
      ) : null}
    </section>
  );
}
