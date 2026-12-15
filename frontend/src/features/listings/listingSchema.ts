import type { ErrorSummaryItem } from '../../components/feedback/ErrorSummary';
import type { ApiError } from '../../lib/errors';
import type { ListingDraft, ListingManageView, Money } from './listingTypes';

export const CONDITIONS = [
  { value: 'NEW', label: 'New' },
  { value: 'LIKE_NEW', label: 'Like new' },
  { value: 'GOOD', label: 'Good' },
  { value: 'FAIR', label: 'Fair' },
  { value: 'FOR_PARTS', label: 'For parts' },
] as const;

export interface ListingFormValues {
  title: string;
  description: string;
  categoryId: string;
  condition: string;
  saleMode: string;
  price: string;
  auctionStart: string;
  auctionReserve: string;
  auctionBuyNow: string;
  auctionIncrement: string;
  auctionEndsAt: string;
}

export const EMPTY_LISTING: ListingFormValues = {
  title: '',
  description: '',
  categoryId: '',
  condition: 'GOOD',
  saleMode: 'FIXED_PRICE',
  price: '',
  auctionStart: '',
  auctionReserve: '',
  auctionBuyNow: '',
  auctionIncrement: '1.00',
  auctionEndsAt: '',
};

export const FIELD_IDS = {
  title: 'listing-title',
  description: 'listing-description',
  categoryId: 'listing-category',
  condition: 'listing-condition',
  saleMode: 'listing-sale-mode',
  price: 'listing-price',
  auctionStart: 'listing-auction-start',
  auctionReserve: 'listing-auction-reserve',
  auctionBuyNow: 'listing-auction-buy-now',
  auctionIncrement: 'listing-auction-increment',
  auctionEndsAt: 'listing-auction-ends-at',
  images: 'listing-images',
} as const;

const SERVER_FIELDS: Record<string, string> = {
  title: FIELD_IDS.title,
  description: FIELD_IDS.description,
  categoryId: FIELD_IDS.categoryId,
  condition: FIELD_IDS.condition,
  saleMode: FIELD_IDS.saleMode,
  price: FIELD_IDS.price,
  'auction.startPrice': FIELD_IDS.auctionStart,
  'auction.reservePrice': FIELD_IDS.auctionReserve,
  'auction.buyNowPrice': FIELD_IDS.auctionBuyNow,
  'auction.minimumIncrement': FIELD_IDS.auctionIncrement,
  'auction.endsAt': FIELD_IDS.auctionEndsAt,
  auction: FIELD_IDS.auctionStart,
  images: FIELD_IDS.images,
};

export function toMinor(value: string): number | null {
  const normalized = value.trim().replace(',', '.');
  if (!/^\d+(?:\.\d{0,2})?$/.test(normalized)) {
    return null;
  }
  const [whole = '0', fraction = ''] = normalized.split('.');
  return Number.parseInt(whole, 10) * 100 + Number.parseInt(fraction.padEnd(2, '0') || '0', 10);
}

export function fromMinor(amountMinor: number | null | undefined): string {
  if (amountMinor === null || amountMinor === undefined) {
    return '';
  }
  return (amountMinor / 100).toFixed(2);
}

export function toDateTimeLocal(value: string | null | undefined): string {
  if (!value) {
    return '';
  }
  const date = new Date(value);
  const local = new Date(date.getTime() - date.getTimezoneOffset() * 60_000);
  return local.toISOString().slice(0, 16);
}

export function formFromListing(listing: ListingManageView): ListingFormValues {
  return {
    title: listing.title,
    description: listing.description,
    categoryId: listing.category.id,
    condition: listing.condition,
    saleMode: listing.saleMode,
    price: fromMinor(listing.price?.amountMinor),
    auctionStart: fromMinor(listing.auction?.startPrice.amountMinor),
    auctionReserve: fromMinor(listing.auction?.reservePrice?.amountMinor),
    auctionBuyNow: fromMinor(listing.auction?.buyNowPrice?.amountMinor),
    auctionIncrement: fromMinor(listing.auction?.minimumIncrement.amountMinor ?? 100),
    auctionEndsAt: toDateTimeLocal(listing.auction?.endsAt),
  };
}

export function buildDraft(values: ListingFormValues): ListingDraft {
  const money = (value: string): Money | null => {
    const minor = toMinor(value);
    return minor === null ? null : { amountMinor: minor, currency: 'EUR' };
  };
  return {
    title: values.title.trim(),
    description: values.description.trim(),
    categoryId: values.categoryId,
    condition: values.condition,
    saleMode: values.saleMode,
    price: values.saleMode === 'FIXED_PRICE' ? money(values.price) : null,
    auction:
      values.saleMode === 'AUCTION'
        ? {
            startPrice: money(values.auctionStart) as Money,
            reservePrice: values.auctionReserve.trim() ? money(values.auctionReserve) : null,
            buyNowPrice: values.auctionBuyNow.trim() ? money(values.auctionBuyNow) : null,
            minimumIncrement: money(values.auctionIncrement) as Money,
            endsAt: new Date(values.auctionEndsAt).toISOString(),
          }
        : null,
  };
}

export function validateListing(
  values: ListingFormValues,
  now = new Date(),
): { errors: Record<string, string>; summary: ErrorSummaryItem[] } {
  const errors: Record<string, string> = {};
  const title = values.title.trim();
  const description = values.description.trim();
  if (title.length < 5 || title.length > 120) {
    errors[FIELD_IDS.title] = 'Enter a title between 5 and 120 characters.';
  }
  if (description.length < 20 || description.length > 4000) {
    errors[FIELD_IDS.description] = 'Enter a description between 20 and 4000 characters.';
  } else if (description.includes('<') || description.includes('>')) {
    errors[FIELD_IDS.description] = 'Description must be plain text without HTML.';
  }
  if (!values.categoryId) {
    errors[FIELD_IDS.categoryId] = 'Choose a category.';
  }
  if (!CONDITIONS.some((condition) => condition.value === values.condition)) {
    errors[FIELD_IDS.condition] = 'Choose a condition.';
  }
  if (values.saleMode !== 'FIXED_PRICE' && values.saleMode !== 'AUCTION') {
    errors[FIELD_IDS.saleMode] = 'Choose a sale mode.';
  } else if (values.saleMode === 'FIXED_PRICE') {
    const price = toMinor(values.price);
    if (price === null || price < 100 || price > 100_000_000) {
      errors[FIELD_IDS.price] = 'Enter a price between 1.00 € and 1 000 000.00 €.';
    }
  } else {
    const start = toMinor(values.auctionStart);
    const increment = toMinor(values.auctionIncrement);
    const reserve = values.auctionReserve.trim() ? toMinor(values.auctionReserve) : null;
    const buyNow = values.auctionBuyNow.trim() ? toMinor(values.auctionBuyNow) : null;
    if (start === null || start < 1) {
      errors[FIELD_IDS.auctionStart] = 'Enter a start price of at least 0.01 €.';
    } else if (start > 100_000_000) {
      errors[FIELD_IDS.auctionStart] = 'Enter a start price of at most 1 000 000.00 €.';
    }
    if (increment === null || increment < 1 || increment > 100_000) {
      errors[FIELD_IDS.auctionIncrement] = 'Enter an increment between 0.01 € and 1 000.00 €.';
    }
    if (values.auctionReserve.trim() && reserve === null) {
      errors[FIELD_IDS.auctionReserve] = 'Enter a valid reserve price.';
    } else if (reserve !== null && start !== null && reserve < start) {
      errors[FIELD_IDS.auctionReserve] = 'Reserve must be at least the start price.';
    } else if (reserve !== null && reserve > 100_000_000) {
      errors[FIELD_IDS.auctionReserve] = 'Reserve must be at most 1 000 000.00 €.';
    }
    if (values.auctionBuyNow.trim() && buyNow === null) {
      errors[FIELD_IDS.auctionBuyNow] = 'Enter a valid buy-now price.';
    } else if (buyNow !== null && start !== null && increment !== null) {
      if (buyNow > 100_000_000) {
        errors[FIELD_IDS.auctionBuyNow] = 'Buy-now must be at most 1 000 000.00 €.';
      } else if (buyNow < start + increment) {
        errors[FIELD_IDS.auctionBuyNow] = 'Buy-now must be at least start price plus increment.';
      } else if (reserve !== null && buyNow < reserve) {
        errors[FIELD_IDS.auctionBuyNow] = 'Buy-now must be at least the reserve.';
      }
    }
    const endsAt = values.auctionEndsAt ? new Date(values.auctionEndsAt) : null;
    if (!endsAt || Number.isNaN(endsAt.getTime())) {
      errors[FIELD_IDS.auctionEndsAt] = 'Choose an end time.';
    } else {
      const minimum = now.getTime() + 60 * 60 * 1000;
      const maximum = now.getTime() + 30 * 24 * 60 * 60 * 1000;
      if (endsAt.getTime() < minimum || endsAt.getTime() > maximum) {
        errors[FIELD_IDS.auctionEndsAt] = 'Choose an end time between 1 hour and 30 days from now.';
      }
    }
  }
  const summary = Object.entries(errors).map(([fieldId, message]) => ({ fieldId, message }));
  return { errors, summary };
}

export function serverErrorSummary(error: ApiError): ErrorSummaryItem[] {
  return error.violations.map((violation) => ({
    fieldId: SERVER_FIELDS[violation.field] ?? FIELD_IDS.title,
    message: violation.field === 'images'
      ? 'Add at least one image before publishing.'
      : violation.message,
  }));
}
