import { describe, expect, it } from 'vitest';
import { ApiError, fetchRoute, gpxUrl, routeQuery } from './client';
import type { RouteFeature } from './types';

const A = { lat: 42.6977, lon: 23.3219 };
const B = { lat: 42.668, lon: 23.306 };

function fakeFetch(status: number, body: unknown): typeof fetch {
  return (async (input: RequestInfo | URL) => {
    fakeFetch.lastUrl = String(input);
    return new Response(JSON.stringify(body), {
      status,
      headers: { 'Content-Type': status < 300 ? 'application/geo+json' : 'application/problem+json' },
    });
  }) as typeof fetch;
}
fakeFetch.lastUrl = '';

describe('api client', () => {
  it('sends points as lat,lon with the profile and pushing flag', () => {
    const query = new URLSearchParams(routeQuery(A, B, { profile: 'cargo', pushing: false }));
    expect(query.get('from')).toBe('42.697700,23.321900');
    expect(query.get('to')).toBe('42.668000,23.306000');
    expect(query.get('profile')).toBe('cargo');
    expect(query.get('pushing')).toBe('false');
  });

  it('returns the route feature', async () => {
    const feature = { type: 'Feature', geometry: { type: 'LineString', coordinates: [] }, properties: {} };
    const route: RouteFeature = await fetchRoute(A, B, { profile: 'city', pushing: true }, undefined,
      fakeFetch(200, feature));
    expect(route.type).toBe('Feature');
    expect(fakeFetch.lastUrl).toMatch(/^\/api\/route\?from=/);
  });

  it('turns problem details into an ApiError with the hint', async () => {
    const problem = { title: 'No route', detail: 'No city route', hint: 'Allow pushing', status: 404 };
    const error = await fetchRoute(A, B, { profile: 'city', pushing: false }, undefined, fakeFetch(404, problem))
      .catch((e: unknown) => e);
    expect(error).toBeInstanceOf(ApiError);
    expect((error as ApiError).problem).toMatchObject({ status: 404, title: 'No route', hint: 'Allow pushing' });
  });

  it('links the same route as GPX', () => {
    expect(gpxUrl(A, B, { profile: 'city', pushing: true })).toMatch(/^\/api\/route\/gpx\?from=.*profile=city&pushing=true$/);
  });
});
