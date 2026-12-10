import { describe, expect, it } from 'vitest';
import { listPresets, presetQuery, ratePreset } from './client';

const NONE = { difficulties: [], minKm: null, maxKm: null, near: null, radiusKm: 10 };

describe('preset catalogue in the api client', () => {
  it('sends no filters when none is set', () => {
    expect(presetQuery(NONE)).toBe('');
  });

  it('sends every filter that is set; the radius only with a point', () => {
    const query = new URLSearchParams(presetQuery({
      difficulties: ['EASY', 'MEDIUM'], minKm: 5, maxKm: 20, near: { lat: 42.6977, lon: 23.3219 }, radiusKm: 5,
    }));
    expect(query.get('difficulty')).toBe('EASY,MEDIUM');
    expect(query.get('minKm')).toBe('5');
    expect(query.get('maxKm')).toBe('20');
    expect(query.get('near')).toBe('42.697700,23.321900');
    expect(query.get('radiusKm')).toBe('5');
    expect(new URLSearchParams(presetQuery({ ...NONE, radiusKm: 25 })).has('radiusKm')).toBe(false);
  });

  it('asks for the plain list without a question mark', async () => {
    let url = '';
    const fetchFn = (async (input: RequestInfo | URL) => {
      url = String(input);
      return new Response('[]', { status: 200 });
    }) as typeof fetch;
    await listPresets(NONE, undefined, fetchFn);
    expect(url).toBe('/api/presets');
  });

  it('rates with PUT and sends an empty comment as null', async () => {
    let init: RequestInit = {};
    const fetchFn = (async (_: RequestInfo | URL, i?: RequestInit) => {
      init = i ?? {};
      return new Response('{"username":"ana","stars":4}', { status: 200 });
    }) as typeof fetch;
    await ratePreset('t', 3, 4, '   ', fetchFn);
    expect(init.method).toBe('PUT');
    expect(JSON.parse(String(init.body))).toEqual({ stars: 4, comment: null });
  });
});
