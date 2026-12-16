import { Star } from 'lucide-react';

export interface RatingStarsProps {
  value: number;
  onChange: (value: number) => void;
  disabled?: boolean;
}

const STARS = [1, 2, 3, 4, 5];

export function RatingStars({ value, onChange, disabled = false }: RatingStarsProps) {
  return (
    <fieldset className="space-y-2" disabled={disabled}>
      <legend className="text-sm font-medium">Your rating</legend>
      <div className="flex flex-wrap gap-1">
        {STARS.map((star) => (
          <button
            key={star}
            type="button"
            className="focus-ring rounded-sm p-1 text-2xl leading-none"
            aria-label={`${star} ${star === 1 ? 'star' : 'stars'}`}
            aria-pressed={value === star}
            onClick={() => onChange(star)}
          >
            <Star
              aria-hidden="true"
              className={star <= value ? 'h-7 w-7 fill-current text-warning' : 'h-7 w-7 text-text-muted'}
            />
          </button>
        ))}
      </div>
    </fieldset>
  );
}
