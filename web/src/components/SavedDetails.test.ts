import { describe, expect, it } from 'vitest';
import { fileName } from './SavedDetails';

describe('GPX file name of a saved route', () => {
  it('keeps letters, including Cyrillic, and replaces separators', () => {
    expect(fileName('Южен парк / Витоша: 12 km')).toBe('Южен-парк-Витоша-12-km');
  });

  it('falls back to a fixed name', () => {
    expect(fileName('  ///  ')).toBe('veloroute');
  });
});
