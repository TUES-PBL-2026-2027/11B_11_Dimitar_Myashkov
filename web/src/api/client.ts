import type {
  BBox,
  LatLon,
  Obstacle,
  ObstacleStatus,
  LoginRequest,
  PresetFeature,
  PresetFilter,
  PresetSummary,
  Problem,
  Rating,
  Ratings,
  RegisterRequest,
  ReportRequest,
  RouteFeature,
  RouteOptions,
  SavedRoute,
  SaveRequest,
  Session,
  TripCollection,
  TripRequest,
  User,
} from './types';

/** Base URL of the API; empty = same origin (Vite proxy in development, nginx in Docker). */
const API_BASE: string = import.meta.env.VITE_API_URL ?? '';

const GEOJSON = 'application/geo+json, application/json';

/** Thrown for any non-2xx answer; carries the problem details the API sent. */
export class ApiError extends Error {
  readonly problem: Problem;

  constructor(problem: Problem) {
    super(problem.detail ?? problem.title ?? `HTTP ${problem.status}`);
    this.name = 'ApiError';
    this.problem = problem;
  }

  /** The token is missing, expired or no longer accepted. */
  get unauthorized(): boolean {
    return this.problem.status === 401;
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
  return call<RouteFeature>(`/api/route?${routeQuery(from, to, options)}`, { accept: GEOJSON, signal, fetchFn });
}

export function tripQuery(trip: TripRequest, options: RouteOptions): string {
  const params = new URLSearchParams({
    from: point(trip.from),
    km: String(trip.km),
    hills: trip.hills,
    profile: options.profile,
    pushing: String(options.pushing),
  });
  if (trip.kind !== 'loop') {
    if (!trip.other) throw new Error('A destination or stop is needed');
    params.set(trip.kind, point(trip.other));
  }
  return params.toString();
}

/** Up to 3 trips of about the wanted length. Planning takes a few seconds. */
export async function fetchTrip(
  trip: TripRequest,
  options: RouteOptions,
  signal?: AbortSignal,
  fetchFn: typeof fetch = fetch,
): Promise<TripCollection> {
  return call<TripCollection>(`/api/trip?${tripQuery(trip, options)}`, { accept: GEOJSON, signal, fetchFn });
}

/** Link that downloads the same route as a GPX file. */
export function gpxUrl(from: LatLon, to: LatLon, options: RouteOptions): string {
  return `${API_BASE}/api/route/gpx?${routeQuery(from, to, options)}`;
}

// ---- Accounts ----

export function register(request: RegisterRequest, fetchFn: typeof fetch = fetch): Promise<Session> {
  return call<Session>('/api/auth/register', { method: 'POST', body: request, fetchFn });
}

export function login(request: LoginRequest, fetchFn: typeof fetch = fetch): Promise<Session> {
  return call<Session>('/api/auth/login', { method: 'POST', body: request, fetchFn });
}

export function fetchMe(token: string, fetchFn: typeof fetch = fetch): Promise<User> {
  return call<User>('/api/auth/me', { token, fetchFn });
}

// ---- Saved routes (all need a token) ----

/** Newest first, without their lines. */
export function listSaved(token: string, signal?: AbortSignal, fetchFn: typeof fetch = fetch): Promise<SavedRoute[]> {
  return call<SavedRoute[]>('/api/saved-routes', { token, signal, fetchFn });
}

/** One saved route with its line. */
export function getSaved(token: string, id: number, signal?: AbortSignal,
  fetchFn: typeof fetch = fetch): Promise<SavedRoute> {
  return call<SavedRoute>(`/api/saved-routes/${id}`, { token, signal, fetchFn });
}

export function saveRoute(token: string, request: SaveRequest, fetchFn: typeof fetch = fetch): Promise<SavedRoute> {
  return call<SavedRoute>('/api/saved-routes', { method: 'POST', body: request, token, fetchFn });
}

export async function deleteSaved(token: string, id: number, fetchFn: typeof fetch = fetch): Promise<void> {
  await call<void>(`/api/saved-routes/${id}`, { method: 'DELETE', token, fetchFn });
}

/**
 * The body that saves a route or trip as the API returned it.
 *
 * @param stop the stop of a round trip (the API needs it for that mode, and only for it)
 */
export function toSaveRequest(route: RouteFeature, name: string, stop: LatLon | null): SaveRequest {
  const p = route.properties;
  const trip = p.trip
    ? {
        mode: p.trip.mode,
        km: Math.round(p.trip.targetM / 100) / 10,
        hills: p.trip.hills,
        stop: p.trip.mode === 'ROUND_TRIP' && stop ? ([stop.lon, stop.lat] as [number, number]) : null,
      }
    : null;
  return {
    name: name.trim(),
    profile: p.profile,
    pushing: p.pushing,
    coordinates: route.geometry.coordinates,
    distanceM: p.distanceM,
    ascentM: p.ascentM,
    descentM: p.descentM,
    trip,
  };
}

// ---- Preset routes ----

export function presetQuery(filter: PresetFilter): string {
  const params = new URLSearchParams();
  if (filter.difficulties.length > 0) params.set('difficulty', filter.difficulties.join(','));
  if (filter.minKm !== null) params.set('minKm', String(filter.minKm));
  if (filter.maxKm !== null) params.set('maxKm', String(filter.maxKm));
  if (filter.near) {
    params.set('near', point(filter.near));
    params.set('radiusKm', String(filter.radiusKm));
  }
  return params.toString();
}

/** The catalogue, easiest first (nearest first when filter.near is set). */
export function listPresets(filter: PresetFilter, signal?: AbortSignal,
  fetchFn: typeof fetch = fetch): Promise<PresetSummary[]> {
  const query = presetQuery(filter);
  return call<PresetSummary[]>(`/api/presets${query ? `?${query}` : ''}`, { signal, fetchFn });
}

/** One preset with its line, statistics and elevation profile. */
export function getPreset(id: number, signal?: AbortSignal, fetchFn: typeof fetch = fetch): Promise<PresetFeature> {
  return call<PresetFeature>(`/api/presets/${id}`, { accept: GEOJSON, signal, fetchFn });
}

export function getRatings(id: number, signal?: AbortSignal, fetchFn: typeof fetch = fetch): Promise<Ratings> {
  return call<Ratings>(`/api/presets/${id}/ratings`, { signal, fetchFn });
}

/** Rates a preset, replacing the user's earlier rating. */
export function ratePreset(token: string, id: number, stars: number, comment: string,
  fetchFn: typeof fetch = fetch): Promise<Rating> {
  return call<Rating>(`/api/presets/${id}/rating`, {
    method: 'PUT', token, body: { stars, comment: comment.trim() || null }, fetchFn,
  });
}

export async function deleteRating(token: string, id: number, fetchFn: typeof fetch = fetch): Promise<void> {
  await call<void>(`/api/presets/${id}/rating`, { method: 'DELETE', token, fetchFn });
}

// ---- Obstacles ----

/** {@code west,south,east,north} with 6 decimals (about 10 cm). */
export function bboxParam(box: BBox): string {
  return box.map((v) => v.toFixed(6)).join(',');
}

/** Pending and active reports inside the box (the map layer). */
export function listObstacles(box: BBox, signal?: AbortSignal, fetchFn: typeof fetch = fetch): Promise<Obstacle[]> {
  return call<Obstacle[]>(`/api/obstacles?bbox=${bboxParam(box)}`, { signal, fetchFn });
}

export function reportObstacle(token: string, report: ReportRequest, fetchFn: typeof fetch = fetch): Promise<Obstacle> {
  return call<Obstacle>('/api/obstacles', { method: 'POST', token, body: report, fetchFn });
}

/** Someone else's report: is it still there? Voting again replaces the vote. */
export function voteObstacle(token: string, id: number, stillThere: boolean,
  fetchFn: typeof fetch = fetch): Promise<Obstacle> {
  return call<Obstacle>(`/api/obstacles/${id}/confirm`, { method: 'POST', token, body: { stillThere }, fetchFn });
}

/** Moderators: approve or reopen (ACTIVE), reject or close (RESOLVED). */
export function reviewObstacle(token: string, id: number, status: Exclude<ObstacleStatus, 'PENDING'>,
  fetchFn: typeof fetch = fetch): Promise<Obstacle> {
  return call<Obstacle>(`/api/obstacles/${id}`, { method: 'PATCH', token, body: { status }, fetchFn });
}

/** Moderators: reports waiting for a decision, oldest first. */
export function obstacleQueue(token: string, signal?: AbortSignal, fetchFn: typeof fetch = fetch): Promise<Obstacle[]> {
  return call<Obstacle[]>('/api/obstacles/queue', { token, signal, fetchFn });
}

// ---- Plumbing ----

interface CallOptions {
  method?: 'GET' | 'POST' | 'PUT' | 'PATCH' | 'DELETE';
  body?: unknown;
  token?: string;
  accept?: string;
  signal?: AbortSignal;
  fetchFn?: typeof fetch;
}

async function call<T>(path: string, options: CallOptions): Promise<T> {
  const headers: Record<string, string> = { Accept: options.accept ?? 'application/json' };
  if (options.body !== undefined) headers['Content-Type'] = 'application/json';
  if (options.token) headers.Authorization = `Bearer ${options.token}`;
  const fetchFn = options.fetchFn ?? fetch;
  const response = await fetchFn(`${API_BASE}${path}`, {
    method: options.method ?? 'GET',
    headers,
    body: options.body === undefined ? undefined : JSON.stringify(options.body),
    signal: options.signal,
  });
  if (!response.ok) {
    throw new ApiError(await problemOf(response));
  }
  if (response.status === 204) return undefined as T;
  return (await response.json()) as T;
}

async function problemOf(response: Response): Promise<Problem> {
  try {
    const body = (await response.json()) as Partial<Problem>;
    return { ...body, status: response.status };
  } catch {
    return { status: response.status, title: response.statusText };
  }
}
