import { describe, expect, it } from 'vitest';
import { toGpx } from './gpx';
import type { RouteFeature } from './api/types';

describe('gpx', () => {
  it('writes every point, with elevation when known, and escapes the name', () => {
    const route = {
      type: 'Feature',
      geometry: { type: 'LineString', coordinates: [[23.3219, 42.6977, 550.04], [23.306, 42.668]] },
      properties: {},
    } as unknown as RouteFeature;
    const gpx = toGpx(route, 'Loop <10 km> & back');
    expect(gpx).toContain('<trkpt lat="42.697700" lon="23.321900"><ele>550.0</ele></trkpt>');
    expect(gpx).toContain('<trkpt lat="42.668000" lon="23.306000"></trkpt>');
    expect(gpx).toContain('<name>Loop &lt;10 km&gt; &amp; back</name>');
  });
});
