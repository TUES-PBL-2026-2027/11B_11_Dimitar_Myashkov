import { useEffect, useState } from 'react';
import { ApiError, fetchRoute, gpxUrl } from './api/client';
import type { LatLon, Problem, Profile, RouteFeature } from './api/types';
import { ElevationChart } from './components/ElevationChart';
import { MapView } from './components/MapView';
import { RouteStats } from './components/RouteStats';
import { LangContext, translate, type Key, type Lang } from './i18n';

const PROFILES: Profile[] = ['city', 'mountain', 'cargo'];

type RouteState =
  | { status: 'idle' }
  | { status: 'loading' }
  | { status: 'done'; route: RouteFeature }
  | { status: 'error'; problem: Problem | null };

export function App() {
  const [lang, setLang] = useState<Lang>(() => (localStorage.getItem('lang') === 'en' ? 'en' : 'bg'));
  const [from, setFrom] = useState<LatLon | null>(null);
  const [to, setTo] = useState<LatLon | null>(null);
  const [profile, setProfile] = useState<Profile>('city');
  const [pushing, setPushing] = useState(true);
  const [state, setState] = useState<RouteState>({ status: 'idle' });
  const t = (key: Key) => translate(lang, key);

  useEffect(() => {
    localStorage.setItem('lang', lang);
    document.documentElement.lang = lang;
  }, [lang]);

  useEffect(() => {
    if (!from || !to) {
      setState({ status: 'idle' });
      return;
    }
    const controller = new AbortController();
    setState({ status: 'loading' });
    fetchRoute(from, to, { profile, pushing }, controller.signal)
      .then((route) => setState({ status: 'done', route }))
      .catch((error: unknown) => {
        if (controller.signal.aborted) return;
        setState({ status: 'error', problem: error instanceof ApiError ? error.problem : null });
      });
    return () => controller.abort();
  }, [from, to, profile, pushing]);

  function pick(point: LatLon) {
    if (!from || (from && to)) {
      setFrom(point);
      setTo(null);
    } else {
      setTo(point);
    }
  }

  const route = state.status === 'done' ? state.route : null;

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
          <p className="hint">{t('howTo')}</p>

          <div className="points">
            <PointRow color="#16a34a" label={t('from')} point={from} placeholder={t('notSet')} />
            <PointRow color="#dc2626" label={t('to')} point={to} placeholder={t('notSet')} />
            <div className="buttons">
              <button type="button" disabled={!from || !to} onClick={() => { setFrom(to); setTo(from); }}>
                ⇅ {t('swap')}
              </button>
              <button type="button" disabled={!from && !to} onClick={() => { setFrom(null); setTo(null); }}>
                {t('clear')}
              </button>
            </div>
          </div>

          <label className="field">
            {t('bike')}
            <select value={profile} onChange={(e) => setProfile(e.target.value as Profile)}>
              {PROFILES.map((p) => (
                <option key={p} value={p}>{t(`profile.${p}`)}</option>
              ))}
            </select>
          </label>
          <label className="check">
            <input type="checkbox" checked={pushing} onChange={(e) => setPushing(e.target.checked)} />
            {t('pushing')}
          </label>

          {state.status === 'loading' && <p className="status">{t('routing')}</p>}
          {state.status === 'error' && (
            <div className="error" role="alert">
              <strong>{state.problem?.title ?? t('errorTitle')}</strong>
              <p>{state.problem?.detail ?? t('networkError')}</p>
              {state.problem?.hint && !pushing && (
                <button type="button" onClick={() => setPushing(true)}>{t('allowPushing')}</button>
              )}
            </div>
          )}
          {route && from && to && (
            <>
              <RouteStats stats={route.properties} lang={lang} />
              <h2>{t('elevation')}</h2>
              <ElevationChart profile={route.properties.elevationProfile} />
              <a className="button" href={gpxUrl(from, to, { profile, pushing })} download="veloroute.gpx">
                ⬇ {t('gpx')}
              </a>
            </>
          )}
        </aside>
        <main className="map-area">
          <MapView from={from} to={to} route={route} onPick={pick} onMoveFrom={setFrom} onMoveTo={setTo} />
        </main>
      </div>
    </LangContext.Provider>
  );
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
