import { describe, expect, it } from 'vitest';
import {
  buildBannerInput,
  emptyBannerForm,
  errorSummary,
  formFromBanner,
  serverViolationsToErrors,
  validateBannerForm,
} from './bannerSchema';
import type { BannerAdminView } from './bannerTypes';

function validForm() {
  return {
    ...emptyBannerForm(),
    title: 'Winter sale',
    mediaId: 'm1',
    altText: 'Winter sale up to 50%',
    targetUrl: 'https://example.test/sale',
  };
}

describe('banner form validation (RULE-1104)', () => {
  it('accepts a complete banner and builds the API input', () => {
    const form = validForm();
    expect(validateBannerForm(form)).toEqual({});
    const input = buildBannerInput(form, 3);
    expect(input.title).toBe('Winter sale');
    expect(input.slot).toBe('HOME_HERO');
    expect(input.maxClicks).toBeNull();
    expect(input.version).toBe(3);
    expect(input.startsAt).toMatch(/Z$/);
  });

  it('rejects a non-https target and an overlong target', () => {
    expect(validateBannerForm({ ...validForm(), targetUrl: 'http://example.test' }).targetUrl).toBeDefined();
    expect(validateBannerForm({ ...validForm(), targetUrl: 'not a url' }).targetUrl).toBeDefined();
    expect(
      validateBannerForm({
        ...validForm(),
        targetUrl: `https://example.test/${'a'.repeat(2048)}`,
      }).targetUrl,
    ).toBeDefined();
  });

  it('requires alt text between 5 and 200 characters', () => {
    expect(validateBannerForm({ ...validForm(), altText: 'tiny' }).altText).toBeDefined();
    expect(validateBannerForm({ ...validForm(), altText: 'a'.repeat(201) }).altText).toBeDefined();
  });

  it('requires an end after the start and a positive click cap', () => {
    const form = validForm();
    form.endsAt = form.startsAt;
    expect(validateBannerForm(form).endsAt).toBeDefined();
    expect(validateBannerForm({ ...validForm(), maxClicks: '0' }).maxClicks).toBeDefined();
    expect(validateBannerForm({ ...validForm(), maxClicks: '2.5' }).maxClicks).toBeDefined();
    expect(validateBannerForm({ ...validForm(), maxClicks: '25' }).maxClicks).toBeUndefined();
  });

  it('requires a title, image and whole-number priority', () => {
    const form = validForm();
    form.title = ' ';
    form.mediaId = '';
    form.priority = 'high';
    const errors = validateBannerForm(form);
    expect(errors.title).toBeDefined();
    expect(errors.mediaId).toBeDefined();
    expect(errors.priority).toBeDefined();
    expect(errorSummary(errors).map((item) => item.field)).toEqual(
      expect.arrayContaining(['title', 'mediaId', 'priority']),
    );
  });

  it('maps server violations onto known fields only', () => {
    const errors = serverViolationsToErrors([
      { field: 'targetUrl', message: 'Bad target' },
      { field: 'unknown', message: 'Ignored' },
      { field: 'targetUrl', message: 'Second message' },
    ]);
    expect(errors.targetUrl).toBe('Bad target');
    expect(Object.keys(errors)).toEqual(['targetUrl']);
  });

  it('round-trips an admin banner into form values', () => {
    const banner: BannerAdminView = {
      id: 'b1',
      title: 'Winter sale',
      mediaId: 'm1',
      imageUrl: '/api/v1/media/m1/content',
      altText: 'Winter sale up to 50%',
      targetUrl: 'https://example.test/sale',
      slot: 'CATALOG_SIDE',
      active: false,
      priority: 5,
      maxClicks: 10,
      startsAt: '2026-12-01T10:00:00Z',
      endsAt: '2026-12-31T10:00:00Z',
      createdBy: 'admin-1',
      createdAt: '2026-11-01T00:00:00Z',
      updatedAt: '2026-11-01T00:00:00Z',
      deletedAt: null,
      deleted: false,
      version: 2,
    };
    const form = formFromBanner(banner);
    expect(form.slot).toBe('CATALOG_SIDE');
    expect(form.active).toBe(false);
    expect(form.maxClicks).toBe('10');
    expect(form.priority).toBe('5');
    expect(form.startsAt).not.toBe('');
  });
});
