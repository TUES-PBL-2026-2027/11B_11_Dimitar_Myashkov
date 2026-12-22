import { describe, expect, it } from 'vitest';
import { bboxParam, listObstacles, reportObstacle, reviewObstacle, voteObstacle } from './client';

function recorder(body: unknown) {
  const sent: { url: string; init: RequestInit }[] = [];
  const fetchFn = (async (input: RequestInfo | URL, init?: RequestInit) => {
    sent.push({ url: String(input), init: init ?? {} });
    return new Response(JSON.stringify(body), { status: 200 });
  }) as typeof fetch;
  return { fetchFn, sent };
}

describe('obstacles in the api client', () => {
  it('sends the map area as west,south,east,north', async () => {
    expect(bboxParam([23.3, 42.65, 23.35, 42.7])).toBe('23.300000,42.650000,23.350000,42.700000');
    const { fetchFn, sent } = recorder([]);
    await listObstacles([23.3, 42.65, 23.35, 42.7], undefined, fetchFn);
    expect(sent[0].url).toBe('/api/obstacles?bbox=23.300000,42.650000,23.350000,42.700000');
  });

  it('reports, votes and reviews with the right method and body', async () => {
    const { fetchFn, sent } = recorder({ id: 1 });
    await reportObstacle('t', { lat: 42.7, lon: 23.3, type: 'CONSTRUCTION', description: null }, fetchFn);
    await voteObstacle('t', 1, false, fetchFn);
    await reviewObstacle('t', 1, 'RESOLVED', fetchFn);

    expect(sent.map((s) => [s.init.method, s.url])).toEqual([
      ['POST', '/api/obstacles'],
      ['POST', '/api/obstacles/1/confirm'],
      ['PATCH', '/api/obstacles/1'],
    ]);
    expect(JSON.parse(String(sent[0].init.body))).toEqual({ lat: 42.7, lon: 23.3, type: 'CONSTRUCTION', description: null });
    expect(JSON.parse(String(sent[1].init.body))).toEqual({ stillThere: false });
    expect(JSON.parse(String(sent[2].init.body))).toEqual({ status: 'RESOLVED' });
    expect((sent[2].init.headers as Record<string, string>).Authorization).toBe('Bearer t');
  });
});
