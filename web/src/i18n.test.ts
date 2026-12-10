import { describe, expect, it } from 'vitest';
import { dictionaries } from './i18n';

describe('translations', () => {
  it('every text exists in both languages', () => {
    const bgKeys = Object.keys(dictionaries.bg).sort();
    const enKeys = Object.keys(dictionaries.en).sort();
    expect(enKeys).toEqual(bgKeys);
    for (const lang of ['bg', 'en'] as const) {
      for (const [key, text] of Object.entries(dictionaries[lang])) {
        expect(text.trim(), `${lang}.${key}`).not.toBe('');
      }
    }
  });
});
