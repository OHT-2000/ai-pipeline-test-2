import { describe, expect, it } from 'vitest';
import { render, screen } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { useState } from 'react';
import { expectNoSeriousViolations } from '../../test/axe';
import { MoneyInput, parseAmountMinor } from './MoneyInput';

function Harness() {
  const [value, setValue] = useState('');
  return (
    <form>
      <MoneyInput id="amount" label="Your bid" value={value} onChange={setValue} help="Minimum 10,00 €." />
      <p data-testid="preview">{String(parseAmountMinor(value))}</p>
    </form>
  );
}

describe('money input (AC-081, AC-082)', () => {
  it('parses localized amounts into minor units', () => {
    expect(parseAmountMinor('12')).toBe(1200);
    expect(parseAmountMinor('12,50')).toBe(1250);
    expect(parseAmountMinor('12.5')).toBe(1250);
    expect(parseAmountMinor('1 234,56')).toBe(123456);
    expect(parseAmountMinor('')).toBeNull();
    expect(parseAmountMinor('abc')).toBeNull();
    expect(parseAmountMinor('1,234')).toBeNull();
  });

  it('labels the field, shows the EUR suffix and associates the help text', async () => {
    render(<Harness />);
    const input = screen.getByLabelText(/Your bid/);
    expect(input).toHaveAttribute('aria-describedby', 'amount-help');
    expect(screen.getByText('€')).toBeInTheDocument();

    await userEvent.type(input, '12,50');
    expect(screen.getByTestId('preview')).toHaveTextContent('1250');
    await expectNoSeriousViolations(document.body);
  });

  it('renders an error next to the field and marks it invalid', () => {
    render(
      <MoneyInput
        id="amount"
        label="Your bid"
        value="5"
        onChange={() => undefined}
        error="Your bid is too low."
      />,
    );
    const input = screen.getByLabelText(/Your bid/);
    expect(input).toHaveAttribute('aria-invalid', 'true');
    expect(input).toHaveAttribute('aria-describedby', 'amount-error');
    expect(screen.getByText('Your bid is too low.')).toBeInTheDocument();
  });
});
