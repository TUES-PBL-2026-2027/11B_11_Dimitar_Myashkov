// Types of the VeloRoute REST API (see backend/…/routing/RouteFeature.java).

export type Profile = 'city' | 'mountain' | 'cargo';
export type Hills = 'flat' | 'some' | 'hilly';
export type Difficulty = 'EASY' | 'MEDIUM' | 'HARD';

/** [lon, lat] or [lon, lat, elevation], as in GeoJSON. */
export type Position = [number, number] | [number, number, number];

export interface LatLon {
  lat: number;
  lon: number;
}

export interface RouteProperties {
  profile: Profile;
  pushing: boolean;
  distanceM: number;
  ascentM: number;
  descentM: number;
  maxGrade: number;
  unevenShare: number;
  bikeInfraShare: number;
  pushingM: number;
  difficulty: Difficulty;
  difficultyScore: number;
  /** [distance from start in m, elevation in m] */
  elevationProfile: [number, number][];
  trip?: TripDetails | null;
}

export interface TripDetails {
  mode: 'A_TO_B' | 'ROUND_TRIP' | 'LOOP';
  targetM: number;
  lengthError: number;
  climbPerKm: number;
  hills: Hills;
  viaPoints: Position[];
}

export interface RouteFeature {
  type: 'Feature';
  geometry: { type: 'LineString'; coordinates: Position[] };
  properties: RouteProperties;
}

/** An error from the API (RFC 9457 problem details). */
export interface Problem {
  status: number;
  title?: string;
  detail?: string;
  /** e.g. "allow pushing" when no strict route exists */
  hint?: string;
  /** invalid request fields → message (status 400) */
  errors?: Record<string, string>;
}

export interface RouteOptions {
  profile: Profile;
  pushing: boolean;
}

/** Which trip: to a destination (A→B), to a stop and back, or a loop from home. */
export type TripKind = 'to' | 'stop' | 'loop';

export interface TripRequest {
  from: LatLon;
  /** destination (kind "to") or stop (kind "stop"); ignored for a loop */
  other: LatLon | null;
  kind: TripKind;
  km: number;
  hills: Hills;
}

/** Trip alternatives, best first. */
export interface TripCollection {
  type: 'FeatureCollection';
  mode: TripDetails['mode'];
  targetKm: number;
  hills: Hills;
  features: RouteFeature[];
}

// Accounts (/api/auth) and saved routes (/api/saved-routes).

export type Role = 'USER' | 'MODERATOR';

export interface User {
  id: number;
  username: string;
  email: string;
  role: Role;
}

/** What sign-up and sign-in return; kept in the browser while it is valid. */
export interface Session {
  token: string;
  tokenType: 'Bearer';
  /** ISO 8601 */
  expiresAt: string;
  user: User;
}

export interface RegisterRequest {
  username: string;
  email: string;
  password: string;
}

export interface LoginRequest {
  email: string;
  password: string;
}

export type TripMode = TripDetails['mode'];

export interface SavedTrip {
  mode: TripMode;
  km: number;
  hills: Hills;
  /** [lon, lat] of the stop; only for a round trip */
  stop?: [number, number] | null;
}

export interface SaveRequest {
  name: string;
  profile: Profile;
  pushing: boolean;
  coordinates: Position[];
  distanceM: number;
  ascentM: number;
  descentM: number;
  trip: SavedTrip | null;
}

export interface SavedRoute {
  id: number;
  name: string;
  profile: Profile;
  pushing: boolean;
  distanceM: number;
  ascentM: number;
  descentM: number;
  trip?: SavedTrip;
  /** ISO 8601 */
  createdAt: string;
  /** only when one route is fetched, not in the list; [lon, lat] */
  geometry?: { type: 'LineString'; coordinates: Position[] };
}

// Preset routes (/api/presets).

export interface PresetSummary {
  id: number;
  name: string;
  description?: string;
  area?: string;
  profile: Profile;
  distanceM: number;
  ascentM: number;
  descentM: number;
  maxGrade: number;
  unpavedShare: number;
  bikeInfraShare: number;
  difficulty: Difficulty;
  difficultyScore: number;
  /** [lon, lat] of the first point */
  start: [number, number];
  /** 1–5; absent before the first rating */
  averageStars?: number;
  ratings: number;
  /** metres from the "near" point; only when it was given */
  fromYouM?: number;
}

export interface PresetFilter {
  difficulties: Difficulty[];
  minKm: number | null;
  maxKm: number | null;
  near: LatLon | null;
  radiusKm: number;
}

export interface PresetInfo {
  id: number;
  name: string;
  description?: string;
  area?: string;
  /** [lon, lat] */
  waypoints: [number, number][];
  averageStars?: number;
  ratings: number;
}

/** A preset: the same Feature as /api/route, with the catalogue data in properties.preset. */
export interface PresetFeature extends RouteFeature {
  properties: RouteProperties & { preset: PresetInfo };
}

export interface Rating {
  username: string;
  stars: number;
  comment?: string;
  createdAt: string;
  updatedAt: string;
}

export interface Ratings {
  averageStars?: number;
  count: number;
  /** newest first */
  ratings: Rating[];
}

// Obstacle reports (/api/obstacles).

export type ObstacleType = 'STAIRS' | 'CONSTRUCTION' | 'CLOSED_PATH' | 'HIGH_KERB' | 'OTHER';
export type ObstacleStatus = 'PENDING' | 'ACTIVE' | 'RESOLVED';

export interface Obstacle {
  id: number;
  type: ObstacleType;
  status: ObstacleStatus;
  lat: number;
  lon: number;
  description?: string;
  /** ISO 8601 */
  createdAt: string;
  /** votes that it is still there / gone */
  stillThere: number;
  gone: number;
  /** only in the moderator's queue */
  reportedBy?: string;
}

/** [west, south, east, north] in degrees */
export type BBox = [number, number, number, number];

export interface ReportRequest {
  lat: number;
  lon: number;
  type: ObstacleType;
  description: string | null;
}
