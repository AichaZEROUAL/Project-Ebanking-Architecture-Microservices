import { formatDuration } from './shared-format';

describe('formatDuration', () => {
  it.each([
    [null, '—'],
    [undefined, '—'],
    [0, '0 s'],
    [45, '45 s'],
    [60, '1 min'],
    [200, '3 min 20 s'],
    [3600, '1 h'],
    [7200, '2 h'],
    [8100, '2 h 15 min'],
    [86400, '1 j'],
    [90000, '1 j 1 h'],
    [259200 + 7200, '3 j 2 h'],
  ])('%s seconds is "%s"', (seconds, expected) => {
    expect(formatDuration(seconds as number | null | undefined)).toBe(expected);
  });

  it('rounds to the second and never shows a negative duration', () => {
    expect(formatDuration(59.6)).toBe('1 min');
    expect(formatDuration(-5)).toBe('0 s');
  });
});
