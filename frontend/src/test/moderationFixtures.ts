import { HttpResponse } from 'msw';
import type {
  ModerationAction,
  ModerationActionPage,
  ReportPage,
  ReportSummary,
} from '../features/moderation/moderationTypes';

export function reportSummary(overrides: Partial<ReportSummary> = {}): ReportSummary {
  return {
    id: 'report-0001-aaaa',
    status: 'OPEN',
    listingId: 'listing-1',
    listingTitle: 'Vintage camera',
    listingStatus: 'ACTIVE',
    sellerId: 'seller-1',
    sellerDisplayName: 'Jane Seller',
    reporterId: 'reporter-1',
    reporterDisplayName: 'Bob Reporter',
    reasonCode: 'SPAM',
    details: 'Repeated spam posts.',
    createdAt: new Date(Date.now() - 2 * 60 * 60 * 1000).toISOString(),
    resolvedAt: null,
    resolutionOutcome: null,
    resolutionNotes: null,
    ...overrides,
  };
}

export function reportPage(content: ReportSummary[], overrides: Partial<ReportPage> = {}): ReportPage {
  return {
    content,
    page: 0,
    size: 20,
    totalElements: content.length,
    totalPages: 1,
    ...overrides,
  };
}

export function moderationAction(overrides: Partial<ModerationAction> = {}): ModerationAction {
  return {
    id: 'action-1',
    actorId: 'mod-1',
    actorDisplayName: 'Mod One',
    actorRoles: ['MODERATOR'],
    action: 'HIDE_LISTING',
    targetType: 'LISTING',
    targetId: 'listing-1',
    reasonCode: 'FRAUD',
    notes: 'Counterfeit goods',
    createdAt: new Date(Date.now() - 60 * 60 * 1000).toISOString(),
    ...overrides,
  };
}

export function actionPage(
  content: ModerationAction[],
  overrides: Partial<ModerationActionPage> = {},
): ModerationActionPage {
  return {
    content,
    page: 0,
    size: 20,
    totalElements: content.length,
    totalPages: 1,
    ...overrides,
  };
}

export function problem(status: number, code: string) {
  return HttpResponse.json(
    { status, code, detail: 'problem', errors: [], instance: 'corr-1' },
    { status, headers: { 'Content-Type': 'application/problem+json' } },
  );
}
