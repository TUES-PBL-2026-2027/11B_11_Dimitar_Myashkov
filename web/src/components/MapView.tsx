import { useEffect, useRef } from 'react';
import * as maplibregl from 'maplibre-gl';
import 'maplibre-gl/dist/maplibre-gl.css';
import workerUrl from 'maplibre-gl/dist/maplibre-gl-worker.mjs?url';
import type { FeatureCollection } from 'geojson';
import type { LatLon, RouteFeature } from '../api/types';

// MapLibre finds its worker next to its own file, which Vite moves; give it the bundled one.
maplibregl.setWorkerUrl(workerUrl);

/** OpenFreeMap vector tiles (OpenStreetMap data); free, no key. */
const STYLE_URL = 'https://tiles.openfreemap.org/styles/liberty';
const SOFIA: [number, number] = [23.3219, 42.6977];
const ROUTE_SOURCE = 'route';
const SPOT_SOURCE = 'spots';
const ATTRIBUTION =
  'Elevation: <a href="https://doi.org/10.5523/bris.s5hqmjcdj8yo2ibzi9b4ew3sn" target="_blank">FABDEM V1-2</a> ' +
  '(CC BY-NC-SA 4.0), derived from Copernicus DEM GLO-30';

/** Only the line of a route is drawn. */
export type Line = Pick<RouteFeature, 'geometry'>;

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
  onPick: (point: LatLon) => void;
  onMoveFrom: (point: LatLon) => void;
  onMoveTo: (point: LatLon) => void;
}

/** The map: click to pick points, drag markers to move them, routes drawn on top. */
export function MapView({
  from, to, toColor = '#dc2626', routes, selected = 0, editable = true, fitTo = null, spots = NO_SPOTS, onSpot,
  onPick, onMoveFrom, onMoveTo,
}: Props) {
  const container = useRef<HTMLDivElement>(null);
  const map = useRef<maplibregl.Map | null>(null);
  const markers = useRef<{ from?: maplibregl.Marker; to?: maplibregl.Marker }>({});
  const handlers = useRef({ onPick, onMoveFrom, onMoveTo, onSpot, editable });
  handlers.current = { onPick, onMoveFrom, onMoveTo, onSpot, editable };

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
      if (handlers.current.editable) handlers.current.onPick({ lat: e.lngLat.lat, lon: e.lngLat.lng });
    });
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
      m.on('mouseenter', 'spots', () => { m.getCanvas().style.cursor = 'pointer'; });
      m.on('mouseleave', 'spots', () => { m.getCanvas().style.cursor = ''; });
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
    const draw = () => {
      const source = m.getSource(ROUTE_SOURCE) as maplibregl.GeoJSONSource | undefined;
      source?.setData(collection(routes, selected));
    };
    if (m.isStyleLoaded()) draw();
    else m.once('load', draw);
  }, [routes, selected]);

  useEffect(() => {
    const m = map.current;
    if (!m) return;
    const draw = () => {
      const source = m.getSource(SPOT_SOURCE) as maplibregl.GeoJSONSource | undefined;
      source?.setData({
        type: 'FeatureCollection',
        features: spots.map((spot) => ({
          type: 'Feature' as const,
          geometry: { type: 'Point' as const, coordinates: [spot.lon, spot.lat] },
          properties: { id: spot.id, selected: spot.selected ? 1 : 0 },
        })),
      });
    };
    if (m.isStyleLoaded()) draw();
    else m.once('load', draw);
  }, [spots]);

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

const NO_SPOTS: Spot[] = [];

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
