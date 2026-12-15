import { useEffect, useState, type ReactNode } from 'react';
import { Button } from '../../components/ui/Button';
import { Input } from '../../components/ui/Input';
import type { Category } from '../listings/listingTypes';
import type { CatalogSearchParams } from './catalogTypes';

export interface SearchFiltersProps {
  idPrefix: string;
  values: CatalogSearchParams;
  query: string;
  onQueryChange: (value: string) => void;
  onChange: (patch: CatalogSearchParams) => void;
  onClear: () => void;
  categories: Category[];
}

const SELECT_CLASSES =
  'min-h-control w-full rounded-sm border border-border-control bg-surface px-3 py-2 text-base text-text focus-ring';

function euros(minor: string | undefined): string {
  if (!minor) {
    return '';
  }
  const amount = Number(minor);
  return Number.isFinite(amount) ? (amount / 100).toFixed(2) : '';
}

function minorFromEuros(value: string): string {
  if (!value.trim()) {
    return '';
  }
  const amount = Number(value);
  return Number.isFinite(amount) ? String(Math.round(amount * 100)) : '';
}

function Field({ id, label, children }: { id: string; label: string; children: ReactNode }) {
  return (
    <div className="flex flex-col gap-1">
      <label htmlFor={id} className="text-sm font-medium text-text">
        {label}
      </label>
      {children}
    </div>
  );
}

export function SearchFilters({
  idPrefix,
  values,
  query,
  onQueryChange,
  onChange,
  onClear,
  categories,
}: SearchFiltersProps) {
  const [minPriceDraft, setMinPriceDraft] = useState(() => euros(values.minPriceMinor));
  const [maxPriceDraft, setMaxPriceDraft] = useState(() => euros(values.maxPriceMinor));

  useEffect(() => {
    setMinPriceDraft(euros(values.minPriceMinor));
  }, [values.minPriceMinor]);

  useEffect(() => {
    setMaxPriceDraft(euros(values.maxPriceMinor));
  }, [values.maxPriceMinor]);

  return (
    <form
      role="search"
      aria-label="Catalog filters"
      className="flex flex-col gap-4"
      onSubmit={(event) => event.preventDefault()}
    >
      <Field id={`${idPrefix}-query`} label="Search listings">
        <Input
          id={`${idPrefix}-query`}
          type="search"
          value={query}
          placeholder="Search title or description"
          onChange={(event) => onQueryChange(event.target.value)}
        />
      </Field>

      <Field id={`${idPrefix}-category`} label="Category">
        <select
          id={`${idPrefix}-category`}
          className={SELECT_CLASSES}
          value={values.category ?? ''}
          onChange={(event) => onChange({ category: event.target.value })}
        >
          <option value="">All categories</option>
          {categories.map((category) => (
            <option key={category.id} value={category.slug}>
              {category.name}
            </option>
          ))}
        </select>
      </Field>

      <Field id={`${idPrefix}-sale-mode`} label="Sale type">
        <select
          id={`${idPrefix}-sale-mode`}
          className={SELECT_CLASSES}
          value={values.saleMode ?? ''}
          onChange={(event) => onChange({ saleMode: event.target.value })}
        >
          <option value="">All sale types</option>
          <option value="FIXED_PRICE">Fixed price</option>
          <option value="AUCTION">Auction</option>
        </select>
      </Field>

      <div className="grid grid-cols-2 gap-3">
        <Field id={`${idPrefix}-min-price`} label="Minimum price (EUR)">
          <Input
            id={`${idPrefix}-min-price`}
            type="number"
            min="0"
            step="0.01"
            inputMode="decimal"
            value={minPriceDraft}
            onChange={(event) => setMinPriceDraft(event.target.value)}
            onBlur={() => onChange({ minPriceMinor: minorFromEuros(minPriceDraft) })}
            onKeyDown={(event) => {
              if (event.key === 'Enter') {
                event.currentTarget.blur();
              }
            }}
          />
        </Field>
        <Field id={`${idPrefix}-max-price`} label="Maximum price (EUR)">
          <Input
            id={`${idPrefix}-max-price`}
            type="number"
            min="0"
            step="0.01"
            inputMode="decimal"
            value={maxPriceDraft}
            onChange={(event) => setMaxPriceDraft(event.target.value)}
            onBlur={() => onChange({ maxPriceMinor: minorFromEuros(maxPriceDraft) })}
            onKeyDown={(event) => {
              if (event.key === 'Enter') {
                event.currentTarget.blur();
              }
            }}
          />
        </Field>
      </div>

      <div className="grid grid-cols-2 gap-3">
        <Field id={`${idPrefix}-posted-from`} label="Posted from">
          <Input
            id={`${idPrefix}-posted-from`}
            type="date"
            value={values.postedFrom ?? ''}
            onChange={(event) => onChange({ postedFrom: event.target.value })}
          />
        </Field>
        <Field id={`${idPrefix}-posted-to`} label="Posted to">
          <Input
            id={`${idPrefix}-posted-to`}
            type="date"
            value={values.postedTo ?? ''}
            onChange={(event) => onChange({ postedTo: event.target.value })}
          />
        </Field>
      </div>

      <Field id={`${idPrefix}-sort`} label="Sort by">
        <select
          id={`${idPrefix}-sort`}
          className={SELECT_CLASSES}
          value={values.sort ?? 'newest'}
          onChange={(event) => onChange({ sort: event.target.value })}
        >
          <option value="newest">Newest</option>
          <option value="ending_soon">Ending soon</option>
          <option value="price_asc">Price: low to high</option>
          <option value="price_desc">Price: high to low</option>
        </select>
      </Field>

      <Button variant="secondary" onClick={onClear}>
        Clear filters
      </Button>
    </form>
  );
}
