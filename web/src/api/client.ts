import type { LatLon, Problem, RouteFeature, RouteOptions } from './types';

/** Base URL of the API; empty = same origin (Vite proxy in development, nginx in Docker). */
const API_BASE: string = import.meta.env.VITE_API_URL ?? '';

/** Thrown for any non-2xx answer; carries the problem details the API sent. */
export class ApiError extends Error {
  readonly problem: Problem;

  constructor(problem: Problem) {
    super(problem.detail ?? problem.title ?? `HTTP ${problem.status}`);
    this.name = 'ApiError';
    this.problem = problem;
  }
}

export function point(p: LatLon): string {
  return `${p.lat.toFixed(6)},${p.lon.toFixed(6)}`;
}

export function routeQuery(from: LatLon, to: LatLon, options: RouteOptions): string {
  const params = new URLSearchParams({
    from: point(from),
    to: point(to),
    profile: options.profile,
    pushing: String(options.pushing),
  });
  return params.toString();
}

export async function fetchRoute(
  from: LatLon,
  to: LatLon,
  options: RouteOptions,
  signal?: AbortSignal,
  fetchFn: typeof fetch = fetch,
): Promise<RouteFeature> {
  const response = await fetchFn(`${API_BASE}/api/route?${routeQuery(from, to, options)}`, {
    headers: { Accept: 'application/geo+json, application/json' },
    signal,
  });
  if (!response.ok) {
    throw new ApiError(await problemOf(response));
  }
  return (await response.json()) as RouteFeature;
}

/** Link that downloads the same route as a GPX file. */
export function gpxUrl(from: LatLon, to: LatLon, options: RouteOptions): string {
  return `${API_BASE}/api/route/gpx?${routeQuery(from, to, options)}`;
}

async function problemOf(response: Response): Promise<Problem> {
  try {
    const body = (await response.json()) as Partial<Problem>;
    return { ...body, status: response.status };
  } catch {
    return { status: response.status, title: response.statusText };
  }
}
