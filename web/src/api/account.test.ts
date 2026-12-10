import { describe, expect, it } from 'vitest';
import { ApiError, deleteSaved, listSaved, saveRoute, toSaveRequest } from './client';
import type { RouteFeature } from './types';

interface Sent {
  url: string;
  init: RequestInit;
}

function recorder(status: number, body?: unknown): { fetchFn: typeof fetch; sent: Sent[] } {
  const sent: Sent[] = [];
  const fetchFn = (async (input: RequestInfo | URL, init?: RequestInit) => {
    sent.push({ url: String(input), init: init ?? {} });
    return new Response(body === undefined ? null : JSON.stringify(body), { status });
  }) as typeof fetch;
  return { fetchFn, sent };
}

function route(trip: RouteFeature['properties']['trip'] = null): RouteFeature {
  return {
    type: 'Feature',
    geometry: { type: 'LineString', coordinates: [[23.32, 42.69, 550], [23.33, 42.70, 560]] },
    properties: {
      profile: 'mountain', pushing: false, distanceM: 1234.5, ascentM: 12, descentM: 3, maxGrade: 4,
      unevenShare: 0, bikeInfraShare: 0.5, pushingM: 0, difficulty: 'EASY', difficultyScore: 2,
      elevationProfile: [], trip,
    },
  };
}

describe('saved routes in the api client', () => {
  it('sends the token as a bearer header', async () => {
    const { fetchFn, sent } = recorder(200, []);
    await listSaved('t0k3n', undefined, fetchFn);
    expect(sent[0].url).toBe('/api/saved-routes');
    expect((sent[0].init.headers as Record<string, string>).Authorization).toBe('Bearer t0k3n');
  });

  it('posts the route as JSON', async () => {
    const { fetchFn, sent } = recorder(201, { id: 7 });
    const saved = await saveRoute('t', toSaveRequest(route(), 'Home', null), fetchFn);
    expect(saved.id).toBe(7);
    expect(sent[0].init.method).toBe('POST');
    expect(JSON.parse(String(sent[0].init.body))).toMatchObject({ name: 'Home', profile: 'mountain', trip: null });
  });

  it('accepts the empty answer of a delete', async () => {
    const { fetchFn, sent } = recorder(204);
    await expect(deleteSaved('t', 7, fetchFn)).resolves.toBeUndefined();
    expect(sent[0].init.method).toBe('DELETE');
    expect(sent[0].url).toBe('/api/saved-routes/7');
  });

  it('marks a refused token', async () => {
    const { fetchFn } = recorder(401, { title: 'Not signed in' });
    const error = await listSaved('old', undefined, fetchFn).catch((e: unknown) => e);
    expect(error).toBeInstanceOf(ApiError);
    expect((error as ApiError).unauthorized).toBe(true);
  });
});

describe('toSaveRequest', () => {
  it('takes the line and numbers of a plain route', () => {
    const body = toSaveRequest(route(), '  To work  ', null);
    expect(body).toMatchObject({
      name: 'To work', profile: 'mountain', pushing: false, distanceM: 1234.5, ascentM: 12, descentM: 3, trip: null,
    });
    expect(body.coordinates).toHaveLength(2);
  });

  it('keeps the stop of a round trip as [lon, lat]', () => {
    const trip = { mode: 'ROUND_TRIP' as const, targetM: 6000, lengthError: 0, climbPerKm: 3, hills: 'flat' as const,
      viaPoints: [] };
    const body = toSaveRequest(route(trip), 'Shop', { lat: 42.7, lon: 23.3 });
    expect(body.trip).toEqual({ mode: 'ROUND_TRIP', km: 6, hills: 'flat', stop: [23.3, 42.7] });
  });

  it('never sends a stop for a loop', () => {
    const trip = { mode: 'LOOP' as const, targetM: 12_340, lengthError: 0, climbPerKm: 3, hills: 'hilly' as const,
      viaPoints: [] };
    expect(toSaveRequest(route(trip), 'Loop', { lat: 42.7, lon: 23.3 }).trip).toEqual(
      { mode: 'LOOP', km: 12.3, hills: 'hilly', stop: null });
  });
});
