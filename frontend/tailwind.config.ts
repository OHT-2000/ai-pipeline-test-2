import type { Config } from 'tailwindcss';

const token = (name: string) => `var(--color-${name})`;

export default {
  content: ['./index.html', './src/**/*.{ts,tsx}'],
  theme: {
    screens: {
      tablet: '768px',
      desktop: '1024px',
      wide: '1280px',
    },
    extend: {
      colors: {
        background: token('background'),
        surface: token('surface'),
        'surface-raised': token('surface-raised'),
        'surface-muted': token('surface-muted'),
        'surface-sunken': token('surface-sunken'),
        text: token('text'),
        'text-muted': token('text-muted'),
        border: token('border'),
        'border-control': token('border-control'),
        primary: token('primary'),
        'primary-hover': token('primary-hover'),
        'on-primary': token('on-primary'),
        success: token('success'),
        'success-surface': token('success-surface'),
        warning: token('warning'),
        'warning-surface': token('warning-surface'),
        danger: token('danger'),
        'danger-surface': token('danger-surface'),
        info: token('info'),
        'info-surface': token('info-surface'),
        rating: token('rating'),
        'rating-empty': token('rating-empty'),
        focus: token('focus'),
        overlay: token('overlay'),
      },
      fontFamily: {
        sans: ['Inter', 'system-ui', '-apple-system', 'Segoe UI', 'sans-serif'],
        mono: ['JetBrains Mono', 'ui-monospace', 'SFMono-Regular', 'monospace'],
      },
      fontSize: {
        xs: '0.75rem',
        sm: '0.875rem',
        base: '1rem',
        lg: '1.125rem',
        xl: '1.25rem',
        '2xl': '1.5rem',
        '3xl': '1.875rem',
        '4xl': '2.25rem',
      },
      lineHeight: {
        tight: '1.25',
        normal: '1.5',
        relaxed: '1.6',
      },
      spacing: {
        1: '4px',
        2: '8px',
        3: '12px',
        4: '16px',
        6: '24px',
        8: '32px',
        12: '48px',
        16: '64px',
      },
      borderRadius: {
        sm: '4px',
        md: '8px',
        lg: '12px',
        pill: '999px',
      },
      boxShadow: {
        raised: '0 1px 2px rgba(0,0,0,0.08), 0 4px 12px rgba(0,0,0,0.08)',
      },
      maxWidth: {
        container: '1280px',
        prose: '72ch',
      },
      minHeight: {
        control: '44px',
      },
      minWidth: {
        control: '44px',
      },
      transitionDuration: {
        fast: '120ms',
        normal: '200ms',
        dialog: '240ms',
      },
      transitionTimingFunction: {
        standard: 'cubic-bezier(0.2, 0, 0, 1)',
      },
      zIndex: {
        header: '20',
        drawer: '40',
        dialog: '50',
        toast: '60',
      },
    },
  },
  plugins: [],
} satisfies Config;
