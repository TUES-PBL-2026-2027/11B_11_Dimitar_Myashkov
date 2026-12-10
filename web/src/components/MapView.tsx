import { useEffect, useRef } from 'react';
import * as maplibregl from 'maplibre-gl';
import 'maplibre-gl/dist/maplibre-gl.css';
import workerUrl from 'maplibre-gl/dist/maplibre-gl-worker.mjs?url';
import type { FeatureCollection } from 'geojson';
import type { BBox, LatLon, ObstacleStatus, RouteFeature } from '../api/types';

// MapLibre finds its worker next to its own file, which Vite moves; give it the bundled one.
maplibregl.setWorkerUrl(workerUrl);

/** OpenFreeMap vector tiles (OpenStreetMap data); free, no key. */
const STYLE_URL = 'https://tiles.openfreemap.org/styles/liberty';
const SOFIA: [number, number] = [23.3219, 42.6977];
const ROUTE_SOURCE = 'route';
const SPOT_SOURCE = 'spots';
const OBSTACLE_SOURCE = 'obstacles';
/** Layers whose dots are clicked for themselves, not to put a route point there. */
const CLICKABLE = ['spots', 'obstacles'];
const ATTRIBUTION =
  'Elevation: <a href="https://doi.org/10.5523/bris.s5hqmjcdj8yo2ibzi9b4ew3sn" target="_blank">FABDEM V1-2</a> ' +
  '(CC BY-NC-SA 4.0), derived from Copernicus DEM GLO-30';

/** Only the line of a route is drawn. */
export type Line = Pick<RouteFeature, 'geometry'>;

/** A reported obstacle on the map; NEW is the place of a report being written. */
export interface ObstacleDot {
  id: number;
  lat: number;
  lon: number;
  status: ObstacleStatus | 'NEW';
  selected: boolean;
}

/** A clickable dot, e.g. where a preset route starts. */
export interface Spot {
  id: number;
  lat: number;
  lon: number;
  selected: boolean;
}

interface Props {
  from: LatLon | null;
  /** destination or stop; hidden when null */
  to: LatLon | null;
  /** marker colour of the second point: red for a destination, amber for a stop */
  toColor?: string;
  /** routes to draw; the selected one on top, the others faint */
  routes: Line[];
  selected?: number;
  /** false: clicks do nothing and markers cannot be dragged (a saved route is only shown) */
  editable?: boolean;
  /** zoom to this line whenever a different one is given */
  fitTo?: Line | null;
  spots?: Spot[];
  onSpot?: (id: number) => void;
  obstacles?: ObstacleDot[];
  onObstacle?: (id: number) => void;
  /** the visible area, after every move (to load what is in it) */
  onBounds?: (box: BBox) => void;
  onPick: (point: LatLon) => void;
  onMoveFrom: (point: LatLon) => void;
  onMoveTo: (point: LatLon) => void;
}

/** The map: click to pick points, drag markers to move them, routes drawn on top. */
export function MapView({
  from, to, toColor = '#dc2626', routes, selected = 0, editable = true, fitTo = null, spots = NO_SPOTS, onSpot,
  obstacles = NO_OBSTACLES, onObstacle, onBounds, onPick, onMoveFrom, onMoveTo,
}: Props) {
  const container = useRef<HTMLDivElement>(null);
  const map = useRef<maplibregl.Map | null>(null);
  const markers = useRef<{ from?: maplibregl.Marker; to?: maplibregl.Marker }>({});
  const handlers = useRef({ onPick, onMoveFrom, onMoveTo, onSpot, onObstacle, onBounds, editable });
  handlers.current = { onPick, onMoveFrom, onMoveTo, onSpot, onObstacle, onBounds, editable };

  useEffect(() => {
    if (!container.current) return;
    const m = new maplibregl.Map({
      container: container.current,
      style: STYLE_URL,
      center: SOFIA,
      zoom: 12.5,
      attributionControl: { compact: true, customAttribution: ATTRIBUTION },
    });
    m.addControl(new maplibregl.NavigationControl({ visualizePitch: false }), 'top-right');
    m.addControl(new maplibregl.ScaleControl({ unit: 'metric' }), 'bottom-left');
    m.on('click', (e) => {
      const layers = CLICKABLE.filter((id) => m.getLayer(id));
      if (layers.length > 0 && m.queryRenderedFeatures(e.point, { layers }).length > 0) return;
      if (handlers.current.editable) handlers.current.onPick({ lat: e.lngLat.lat, lon: e.lngLat.lng });
    });
    const reportBounds = () => {
      const b = m.getBounds();
      handlers.current.onBounds?.([b.getWest(), b.getSouth(), b.getEast(), b.getNorth()]);
    };
    m.on('moveend', reportBounds);
    m.on('load', () => {
      m.addSource(ROUTE_SOURCE, { type: 'geojson', data: emptyCollection() });
      m.addLayer({
        id: 'route-other',
        type: 'line',
        source: ROUTE_SOURCE,
        filter: ['==', ['get', 'selected'], 0],
        layout: { 'line-join': 'round', 'line-cap': 'round' },
        paint: { 'line-color': '#475569', 'line-width': 4, 'line-opacity': 0.55 },
      });
      m.addLayer({
        id: 'route-casing',
        type: 'line',
        source: ROUTE_SOURCE,
        filter: ['==', ['get', 'selected'], 1],
        layout: { 'line-join': 'round', 'line-cap': 'round' },
        paint: { 'line-color': '#ffffff', 'line-width': 9 },
      });
      m.addLayer({
        id: 'route-line',
        type: 'line',
        source: ROUTE_SOURCE,
        filter: ['==', ['get', 'selected'], 1],
        layout: { 'line-join': 'round', 'line-cap': 'round' },
        paint: { 'line-color': '#0f766e', 'line-width': 5 },
      });
      m.addSource(SPOT_SOURCE, { type: 'geojson', data: emptyCollection() });
      m.addLayer({
        id: 'spots',
        type: 'circle',
        source: SPOT_SOURCE,
        paint: {
          'circle-radius': ['case', ['==', ['get', 'selected'], 1], 9, 7],
          'circle-color': ['case', ['==', ['get', 'selected'], 1], '#0f766e', '#ffffff'],
          'circle-stroke-color': '#0f766e',
          'circle-stroke-width': 3,
        },
      });
      m.on('click', 'spots', (e) => {
        const id = e.features?.[0]?.properties?.id;
        if (typeof id === 'number') handlers.current.onSpot?.(id);
      });
      m.addSource(OBSTACLE_SOURCE, { type: 'geojson', data: emptyCollection() });
      m.addLayer({
        id: 'obstacles',
        type: 'circle',
        source: OBSTACLE_SOURCE,
        paint: {
          'circle-radius': ['case', ['==', ['get', 'selected'], 1], 10, 7],
          'circle-color': ['match', ['get', 'status'], 'ACTIVE', '#dc2626', 'NEW', '#2563eb', '#f59e0b'],
          'circle-opacity': ['match', ['get', 'status'], 'PENDING', 0.75, 1],
          'circle-stroke-color': '#ffffff',
          'circle-stroke-width': 2,
        },
      });
      m.on('click', 'obstacles', (e) => {
        const id = e.features?.[0]?.properties?.id;
        if (typeof id === 'number' && id > 0) handlers.current.onObstacle?.(id);
      });
      for (const layer of CLICKABLE) {
        m.on('mouseenter', layer, () => { m.getCanvas().style.cursor = 'pointer'; });
        m.on('mouseleave', layer, () => { m.getCanvas().style.cursor = ''; });
      }
      reportBounds();
    });
    map.current = m;
    return () => {
      m.remove();
      map.current = null;
    };
  }, []);

  useEffect(() => {
    syncMarker('from', from, '#16a34a', (p) => handlers.current.onMoveFrom(p));
  }, [from]);

  useEffect(() => {
    markers.current.to?.remove(); // the colour may have changed
    markers.current.to = undefined;
    syncMarker('to', to, toColor, (p) => handlers.current.onMoveTo(p));
  }, [to, toColor]);

  useEffect(() => {
    markers.current.from?.setDraggable(editable);
    markers.current.to?.setDraggable(editable);
  }, [editable]);

  useEffect(() => {
    const m = map.current;
    const coordinates = fitTo?.geometry.coordinates ?? [];
    if (!m || coordinates.length < 2) return;
    const bounds = new maplibregl.LngLatBounds();
    for (const [lon, lat] of coordinates) bounds.extend([lon, lat]);
    m.fitBounds(bounds, { padding: 48, maxZoom: 16, duration: 600 });
  }, [fitTo]);

  useEffect(() => {
    const m = map.current;
    if (!m) return;
    withSource(m, ROUTE_SOURCE, (source) => source.setData(collection(routes, selected)));
  }, [routes, selected]);

  useEffect(() => {
    const m = map.current;
    if (!m) return;
    withSource(m, SPOT_SOURCE, (source) => source.setData({
        type: 'FeatureCollection',
        features: spots.map((spot) => ({
          type: 'Feature' as const,
          geometry: { type: 'Point' as const, coordinates: [spot.lon, spot.lat] },
          properties: { id: spot.id, selected: spot.selected ? 1 : 0 },
        })),
      }));
  }, [spots]);

  useEffect(() => {
    const m = map.current;
    if (!m) return;
    withSource(m, OBSTACLE_SOURCE, (source) => source.setData({
        type: 'FeatureCollection',
        features: obstacles.map((o) => ({
          type: 'Feature' as const,
          geometry: { type: 'Point' as const, coordinates: [o.lon, o.lat] },
          properties: { id: o.id, status: o.status, selected: o.selected ? 1 : 0 },
        })),
      }));
  }, [obstacles]);

  function syncMarker(which: 'from' | 'to', point: LatLon | null, color: string, onMove: (p: LatLon) => void) {
    const m = map.current;
    if (!m) return;
    const existing = markers.current[which];
    if (!point) {
      existing?.remove();
      markers.current[which] = undefined;
      return;
    }
    if (existing) {
      existing.setLngLat([point.lon, point.lat]);
      return;
    }
    const marker = new maplibregl.Marker({ color, draggable: handlers.current.editable }).setLngLat([point.lon, point.lat]).addTo(m);
    marker.on('dragend', () => {
      const p = marker.getLngLat();
      onMove({ lat: p.lat, lon: p.lng });
    });
    markers.current[which] = marker;
  }

  return <div ref={container} className="map" aria-label="map" />;
}

/**
 * Runs {@code apply} with a GeoJSON source: at once if it exists, else when the map has loaded (the
 * sources are added on load). Not isStyleLoaded(): that is false while any source is updating, and
 * the load event does not come again.
 */
function withSource(m: maplibregl.Map, id: string, apply: (source: maplibregl.GeoJSONSource) => void) {
  const source = m.getSource(id) as maplibregl.GeoJSONSource | undefined;
  if (source) apply(source);
  else m.once('load', () => apply(m.getSource(id) as maplibregl.GeoJSONSource));
}

const NO_SPOTS: Spot[] = [];
const NO_OBSTACLES: ObstacleDot[] = [];

function emptyCollection(): FeatureCollection {
  return { type: 'FeatureCollection', features: [] };
}

/** Only the lines go to the map; the selected one is drawn last, on top. */
function collection(routes: Line[], selected: number): FeatureCollection {
  const features = routes.map((route, index) => ({
    type: 'Feature' as const,
    geometry: route.geometry,
    properties: { selected: index === selected ? 1 : 0 },
  }));
  features.sort((a, b) => a.properties.selected - b.properties.selected);
  return { type: 'FeatureCollection', features };
}
