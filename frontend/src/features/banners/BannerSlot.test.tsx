import { describe, expect, it } from 'vitest';
import { render, screen, waitFor } from '@testing-library/react';
import { http, HttpResponse } from 'msw';
import { renderApp } from '../../test/render';
import { server } from '../../test/server';
import { BannerSlot } from '../../components/layout/BannerSlot';
import type { PublicBanner } from './bannerTypes';

const BANNER: PublicBanner = {
  id: 'b1',
  title: 'Winter sale',
  imageUrl: '/api/v1/media/m1/content',
  altText: 'Winter sale up to 50%',
  targetUrl: 'https://example.test/sale',
  slot: 'HOME_HERO',
};

function problem(status: number, code: string) {
  return HttpResponse.json(
    { type: 'about:blank', title: 'Error', status, code, detail: 'No banner' },
    { status, headers: { 'Content-Type': 'application/problem+json' } },
  );
}

describe('public banner slot (AC-126)', () => {
  it('renders an accessible link and records one impression per rendered banner', async () => {
    let impressions = 0;
    server.use(
      http.get('/api/v1/banners', () => HttpResponse.json([BANNER])),
      http.post('/api/v1/banners/:id/impression', () => {
        impressions += 1;
        return new HttpResponse(null, { status: 204 });
      }),
    );

    renderApp(['/']);

    const image = await screen.findByRole('img', { name: 'Winter sale up to 50%' });
    expect(image).toHaveAttribute('src', '/api/v1/media/m1/content');
    expect(image).toHaveAttribute('width', '1200');
    expect(image).toHaveAttribute('height', '400');
    expect(image).toHaveClass('aspect-[3/1]');
    expect(image.closest('[data-banner-slot]')).toHaveClass('max-w-[1200px]');
    const link = image.closest('a');
    expect(link).toHaveAttribute('href', '/api/v1/banners/b1/click');
    expect(link).toHaveAttribute('rel', 'noopener');

    await waitFor(() => expect(impressions).toBe(1));
    await waitFor(() => expect(impressions).toBe(1));
  });

  it('renders nothing for an empty slot', async () => {
    let called = false;
    server.use(
      http.get('/api/v1/banners', () => {
        called = true;
        return HttpResponse.json([]);
      }),
    );

    renderApp(['/']);
    await waitFor(() => expect(called).toBe(true));
    expect(document.querySelector('[data-banner-slot]')).toBeNull();
  });

  it('renders nothing when the banner request fails', async () => {
    let called = false;
    server.use(
      http.get('/api/v1/banners', () => {
        called = true;
        return problem(404, 'MARKETPLACE_NOT_FOUND');
      }),
    );

    renderApp(['/']);
    await waitFor(() => expect(called).toBe(true));
    expect(document.querySelector('[data-banner-slot]')).toBeNull();
  });

  it('requests the catalog and listing slots with their own slot value', async () => {
    const slots: string[] = [];
    server.use(
      http.get('/api/v1/banners', ({ request }) => {
        slots.push(new URL(request.url).searchParams.get('slot') ?? '');
        return HttpResponse.json([]);
      }),
    );

    const catalog = render(<BannerSlot slot="CATALOG_SIDE" />);
    await waitFor(() => expect(slots).toContain('CATALOG_SIDE'));
    catalog.unmount();

    render(<BannerSlot slot="LISTING_DETAIL" />);
    await waitFor(() => expect(slots).toContain('LISTING_DETAIL'));
  });

  it('caps the catalog and detail slots at their approved dimensions', async () => {
    server.use(
      http.get('/api/v1/banners', ({ request }) => {
        const slot = new URL(request.url).searchParams.get('slot') as PublicBanner['slot'];
        return HttpResponse.json([{ ...BANNER, id: `b-${slot}`, slot }]);
      }),
    );

    const catalog = render(<BannerSlot slot="CATALOG_SIDE" />);
    const catalogImage = await screen.findByRole('img', { name: 'Winter sale up to 50%' });
    expect(catalogImage).toHaveAttribute('width', '640');
    expect(catalogImage).toHaveAttribute('height', '480');
    expect(catalogImage).toHaveClass('aspect-[4/3]');
    expect(catalogImage.closest('[data-banner-slot]')).toHaveClass('max-w-[640px]');
    catalog.unmount();

    render(<BannerSlot slot="LISTING_DETAIL" />);
    const detailImage = await screen.findByRole('img', { name: 'Winter sale up to 50%' });
    expect(detailImage).toHaveAttribute('width', '300');
    expect(detailImage).toHaveAttribute('height', '300');
    expect(detailImage).toHaveClass('aspect-square');
    expect(detailImage.closest('[data-banner-slot]')).toHaveClass('max-w-[300px]');
  });
});
