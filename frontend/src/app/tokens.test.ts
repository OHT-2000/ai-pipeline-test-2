import { readFileSync } from 'node:fs';
import { resolve } from 'node:path';
import { describe, expect, it } from 'vitest';

interface TokensFile {
  color: Record<'light' | 'dark', Record<string, string>>;
}

const tokens = JSON.parse(
  readFileSync(resolve(process.cwd(), '../specifications/ux-ui/design-tokens.json'), 'utf8'),
) as TokensFile;

const css = readFileSync(resolve(process.cwd(), 'src/styles/tokens.css'), 'utf8');

function block(selector: string): string {
  const selectorIndex = css.indexOf(selector);
  expect(selectorIndex, `missing ${selector}`).toBeGreaterThan(-1);
  const start = css.indexOf('{', selectorIndex);
  const end = css.indexOf('}', start);
  return css.slice(start + 1, end);
}

const lightBlock = block(":root,\n:root[data-theme='light']");
const darkBlock = block(":root[data-theme='dark']");

function cssValue(source: string, key: string): string | undefined {
  return source.match(new RegExp(`--color-${key}:\\s*([^;]+);`))?.[1]?.trim();
}

function normalize(value: string): string {
  return value.replace(/\s+/g, '').toLowerCase();
}

function luminance(hex: string): number {
  const value = hex.replace('#', '');
  const channels = [0, 2, 4].map((offset) => parseInt(value.slice(offset, offset + 2), 16) / 255);
  const linear = channels.map((channel) =>
    channel <= 0.03928 ? channel / 12.92 : ((channel + 0.055) / 1.055) ** 2.4,
  );
  return 0.2126 * (linear[0] ?? 0) + 0.7152 * (linear[1] ?? 0) + 0.0722 * (linear[2] ?? 0);
}

function contrast(foreground: string, background: string): number {
  const a = luminance(foreground);
  const b = luminance(background);
  return (Math.max(a, b) + 0.05) / (Math.min(a, b) + 0.05);
}

describe('design tokens (AC-167)', () => {
  it('keeps every colour token from design-tokens.json in both CSS themes', () => {
    for (const theme of ['light', 'dark'] as const) {
      const source = theme === 'light' ? lightBlock : darkBlock;
      for (const [key, value] of Object.entries(tokens.color[theme])) {
        const actual = cssValue(source, key);
        expect(actual, `--color-${key} missing from ${theme}`).toBeDefined();
        expect(normalize(actual ?? ''), `--color-${key} in ${theme}`).toBe(normalize(value));
      }
    }
  });

  it('includes the required control-surface and rating tokens', () => {
    for (const key of ['border-control', 'surface-sunken', 'surface-raised', 'rating-empty']) {
      expect(tokens.color.light[key], key).toBeDefined();
      expect(tokens.color.dark[key], key).toBeDefined();
    }
  });

  it('meets 3:1 for control boundaries and focus rings in both themes', () => {
    for (const theme of ['light', 'dark'] as const) {
      const colours = tokens.color[theme];
      expect(
        contrast(colours['border-control'] ?? '', colours.surface ?? ''),
        `border-control on surface (${theme})`,
      ).toBeGreaterThanOrEqual(3);
      expect(
        contrast(colours.focus ?? '', colours.background ?? ''),
        `focus on background (${theme})`,
      ).toBeGreaterThanOrEqual(3);
    }
  });

  it('meets 4.5:1 for body and semantic text pairs in both themes', () => {
    for (const theme of ['light', 'dark'] as const) {
      const colours = tokens.color[theme];
      const pairs: Array<[string, string]> = [
        ['text', 'background'],
        ['text-muted', 'background'],
        ['primary', 'background'],
        ['on-primary', 'primary'],
        ['danger', 'background'],
        ['warning', 'background'],
        ['success', 'background'],
      ];
      for (const [foreground, background] of pairs) {
        expect(
          contrast(colours[foreground] ?? '', colours[background] ?? ''),
          `${foreground} on ${background} (${theme})`,
        ).toBeGreaterThanOrEqual(4.5);
      }
    }
  });
});
