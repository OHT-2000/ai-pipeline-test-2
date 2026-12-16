import { describe, expect, it, vi } from 'vitest';
import { act, render, screen } from '@testing-library/react';
import { Countdown, formatRemaining } from './Countdown';

describe('countdown (AC-081)', () => {
  it('formats remaining time for hours, minutes and seconds', () => {
    expect(formatRemaining(3725)).toBe('1 h 02 min 05 s');
    expect(formatRemaining(125)).toBe('2 min 05 s');
    expect(formatRemaining(9)).toBe('9 s');
    expect(formatRemaining(-5)).toBe('0 s');
  });

  it('does not use a live region for per-second updates', () => {
    render(<Countdown initialSeconds={90} />);
    const element = screen.getByText('1 min 30 s');
    expect(element).toHaveAttribute('aria-live', 'off');
  });

  it('announces the last minute once and the close once', () => {
    vi.useFakeTimers();
    const onMilestone = vi.fn();
    const onEnded = vi.fn();
    render(<Countdown initialSeconds={61} onMilestone={onMilestone} onEnded={onEnded} />);

    act(() => {
      vi.advanceTimersByTime(1000);
    });
    expect(onMilestone).toHaveBeenCalledWith('Ending in less than a minute.');
    for (let tick = 0; tick < 61; tick += 1) {
      act(() => {
        vi.advanceTimersByTime(1000);
      });
    }
    expect(onMilestone).toHaveBeenCalledWith('This auction has ended.');
    expect(onEnded).toHaveBeenCalledTimes(1);
    expect(onMilestone).toHaveBeenCalledTimes(2);
    vi.useRealTimers();
  });
});
