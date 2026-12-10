import { describe, expect, it } from 'vitest';
import { duration, grade, km, metres, percent } from './format';

describe('format', () => {
  it('writes numbers the Bulgarian or English way', () => {
    expect(km(1392.1, 'en')).toBe('1.39 km');
    expect(km(1392.1, 'bg')).toBe('1,39 km');
    expect(metres(27.2, 'en')).toBe('27 m');
    expect(percent(0.144, 'en')).toBe('14 %');
    expect(grade(4.44, 'en')).toBe('4.4 %');
  });

  it('estimates riding time at 15 km/h in 5-minute steps', () => {
    expect(duration(1400, 'en')).toBe('5 min');
    expect(duration(10_000, 'en')).toBe('40 min');
    expect(duration(30_000, 'bg')).toBe('2 ч 0 min');
  });
});
