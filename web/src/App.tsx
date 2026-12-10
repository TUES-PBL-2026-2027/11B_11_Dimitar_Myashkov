import { useEffect, useRef, useState } from 'react';
import { ApiError, fetchRoute, fetchTrip, gpxUrl } from './api/client';
import type { Hills, LatLon, Problem, Profile, RouteFeature, TripKind } from './api/types';
import { ElevationChart } from './components/ElevationChart';
import { MapView } from './components/MapView';
import { RouteStats } from './components/RouteStats';
import { TripList } from './components/TripList';
import { download, toGpx } from './gpx';
import { LangContext, translate, type Key, type Lang } from './i18n';

const PROFILES: Profile[] = ['city', 'mountain', 'cargo'];
const TRIP_KINDS: TripKind[] = ['loop', 'stop', 'to'];
const HILLS: Hills[] = ['flat', 'some', 'hilly'];

type Mode = 'route' | 'trip';

type Result =
  | { status: 'idle' }
  | { status: 'loading' }
  | { status: 'done'; routes: RouteFeature[] }
  | { status: 'error'; problem: Problem | null };

export function App() {
  const [lang, setLang] = useState<Lang>(() => (localStorage.getItem('lang') === 'en' ? 'en' : 'bg'));
  const [mode, setMode] = useState<Mode>('route');
  const [from, setFrom] = useState<LatLon | null>(null);
  const [to, setTo] = useState<LatLon | null>(null);
  const [profile, setProfile] = useState<Profile>('city');
  const [pushing, setPushing] = useState(true);
  const [tripKind, setTripKind] = useState<TripKind>('loop');
  const [tripKm, setTripKm] = useState(10);
  const [hills, setHills] = useState<Hills>('flat');
  const [result, setResult] = useState<Result>({ status: 'idle' });
  const [selected, setSelected] = useState(0);
  const tripRequest = useRef<AbortController | null>(null);
  const t = (key: Key) => translate(lang, key);

  const needsSecondPoint = mode === 'route' || tripKind !== 'loop';
  const second = needsSecondPoint ? to : null;

  useEffect(() => {
    localStorage.setItem('lang', lang);
    document.documentElement.lang = lang;
  }, [lang]);

  // A→B routes are fetched as soon as both points are known; trips only on "Plan" (they take seconds).
  useEffect(() => {
    if (mode !== 'route') return;
    if (!from || !to) {
      setResult({ status: 'idle' });
      return;
    }
    const controller = new AbortController();
    setResult({ status: 'loading' });
    fetchRoute(from, to, { profile, pushing }, controller.signal)
      .then((route) => setResult({ status: 'done', routes: [route] }))
      .catch((error: unknown) => {
        if (!controller.signal.aborted) setResult({ status: 'error', problem: problemOf(error) });
      });
    return () => controller.abort();
  }, [mode, from, to, profile, pushing]);

  // Any change to a trip's inputs makes the shown (or still coming) trips outdated.
  useEffect(() => {
    tripRequest.current?.abort();
    if (mode === 'trip') setResult({ status: 'idle' });
  }, [mode, from, to, profile, pushing, tripKind, tripKm, hills]);

  function planTrip() {
    if (!from || (needsSecondPoint && !to)) return;
    tripRequest.current?.abort();
    const controller = new AbortController();
    tripRequest.current = controller;
    setResult({ status: 'loading' });
    setSelected(0);
    fetchTrip({ from, other: second, kind: tripKind, km: tripKm, hills }, { profile, pushing }, controller.signal)
      .then((trips) => setResult({ status: 'done', routes: trips.features }))
      .catch((error: unknown) => {
        if (!controller.signal.aborted) setResult({ status: 'error', problem: problemOf(error) });
      });
  }

  function pick(point: LatLon) {
    if (!needsSecondPoint) {
      setFrom(point);
    } else if (!from || to) {
      setFrom(point);
      setTo(null);
    } else {
      setTo(point);
    }
  }

  const routes = result.status === 'done' ? result.routes : [];
  const shown = routes[Math.min(selected, routes.length - 1)];
  const canPlan = from !== null && (!needsSecondPoint || to !== null) && tripKm > 0 && tripKm <= 300;

  return (
    <LangContext.Provider value={lang}>
      <div className="app">
        <aside className="panel">
          <header>
            <h1>VeloRoute</h1>
            <button type="button" className="link" onClick={() => setLang(lang === 'bg' ? 'en' : 'bg')}>
              {t('language')}
            </button>
          </header>
          <p className="tagline">{t('tagline')}</p>

          <div className="tabs" role="tablist">
            {(['route', 'trip'] as Mode[]).map((m) => (
              <button key={m} type="button" role="tab" aria-selected={mode === m}
                className={mode === m ? 'tab active' : 'tab'} onClick={() => setMode(m)}>
                {t(m === 'route' ? 'modeRoute' : 'modeTrip')}
              </button>
            ))}
          </div>

          {mode === 'trip' && (
            <label className="field">
              <select value={tripKind} onChange={(e) => setTripKind(e.target.value as TripKind)}>
                {TRIP_KINDS.map((k) => <option key={k} value={k}>{t(`tripKind.${k}`)}</option>)}
              </select>
            </label>
          )}
          <p className="hint">
            {mode === 'route' ? t('howTo') : t(tripKind === 'loop' ? 'tripHowTo.loop' : 'tripHowTo.other')}
          </p>

          <div className="points">
            <PointRow color="#16a34a" label={t('from')} point={from} placeholder={t('notSet')} />
            {needsSecondPoint && (
              <PointRow color={secondColor(mode, tripKind)} label={t(mode === 'trip' && tripKind === 'stop' ? 'stop' : 'to')}
                point={to} placeholder={t('notSet')} />
            )}
            <div className="buttons">
              {needsSecondPoint && (
                <button type="button" disabled={!from || !to} onClick={() => { setFrom(to); setTo(from); }}>
                  ⇅ {t('swap')}
                </button>
              )}
              <button type="button" disabled={!from && !to} onClick={() => { setFrom(null); setTo(null); }}>
                {t('clear')}
              </button>
            </div>
          </div>

          <label className="field">
            {t('bike')}
            <select value={profile} onChange={(e) => setProfile(e.target.value as Profile)}>
              {PROFILES.map((p) => <option key={p} value={p}>{t(`profile.${p}`)}</option>)}
            </select>
          </label>
          <label className="check">
            <input type="checkbox" checked={pushing} onChange={(e) => setPushing(e.target.checked)} />
            {t('pushing')}
          </label>

          {mode === 'trip' && (
            <div className="trip-form">
              <label className="field">
                {t('tripLength')}
                <input type="number" min={1} max={300} step={1} value={tripKm}
                  onChange={(e) => setTripKm(Number(e.target.value))} />
              </label>
              <label className="field">
                {t('hills')}
                <select value={hills} onChange={(e) => setHills(e.target.value as Hills)}>
                  {HILLS.map((h) => <option key={h} value={h}>{t(`hills.${h}`)}</option>)}
                </select>
              </label>
              <button type="button" className="primary" disabled={!canPlan || result.status === 'loading'}
                onClick={planTrip}>
                {t('plan')}
              </button>
              <p className="hint small">{t('noRepeat')}</p>
            </div>
          )}

          {result.status === 'loading' && <p className="status">{t(mode === 'route' ? 'routing' : 'planning')}</p>}
          {result.status === 'error' && (
            <div className="error" role="alert">
              <strong>{result.problem?.title ?? t('errorTitle')}</strong>
              <p>{result.problem?.detail ?? t('networkError')}</p>
              {result.problem?.hint && !pushing && (
                <button type="button" onClick={() => setPushing(true)}>{t('allowPushing')}</button>
              )}
            </div>
          )}

          {mode === 'trip' && routes.length > 0 && (
            <TripList trips={routes} selected={selected} lang={lang} onSelect={setSelected} />
          )}
          {shown && from && (
            <>
              <RouteStats stats={shown.properties} lang={lang} />
              <h2>{t('elevation')}</h2>
              <ElevationChart profile={shown.properties.elevationProfile} />
              {mode === 'route' && to ? (
                <a className="button" href={gpxUrl(from, to, { profile, pushing })} download="veloroute.gpx">
                  ⬇ {t('gpx')}
                </a>
              ) : (
                <button type="button" className="button"
                  onClick={() => download(toGpx(shown, `VeloRoute ${tripKm} km`), 'veloroute-trip.gpx',
                    'application/gpx+xml')}>
                  ⬇ {t('gpx')}
                </button>
              )}
            </>
          )}
        </aside>
        <main className="map-area">
          <MapView from={from} to={second} toColor={secondColor(mode, tripKind)} routes={routes} selected={selected}
            onPick={pick} onMoveFrom={setFrom} onMoveTo={setTo} />
        </main>
      </div>
    </LangContext.Provider>
  );
}

function secondColor(mode: Mode, kind: TripKind): string {
  return mode === 'trip' && kind === 'stop' ? '#d97706' : '#dc2626';
}

function problemOf(error: unknown): Problem | null {
  return error instanceof ApiError ? error.problem : null;
}

function PointRow({ color, label, point, placeholder }: {
  color: string;
  label: string;
  point: LatLon | null;
  placeholder: string;
}) {
  return (
    <div className="point">
      <span className="dot" style={{ background: color }} />
      <span className="label">{label}</span>
      <span className={point ? 'coords' : 'coords empty'}>
        {point ? `${point.lat.toFixed(5)}, ${point.lon.toFixed(5)}` : placeholder}
      </span>
    </div>
  );
}
