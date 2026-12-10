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
