import { useEffect, useMemo, useRef, useState } from 'react';
import {
  ApiError, fetchRoute, fetchTrip, getPreset, gpxUrl, listObstacles, saveRoute, toSaveRequest,
} from './api/client';
import type {
  BBox, Hills, LatLon, Obstacle, Position, PresetFeature, PresetSummary, Problem, Profile, RouteFeature, SavedRoute,
  Session, TripKind,
} from './api/types';
import { AccountForms } from './components/AccountForms';
import { ElevationChart } from './components/ElevationChart';
import { MapView, type Line, type ObstacleDot, type Spot } from './components/MapView';
import { ModerationQueue } from './components/ModerationQueue';
import { ObstacleCard } from './components/ObstacleCard';
import { PresetCatalogue } from './components/PresetCatalogue';
import { PresetDetails } from './components/PresetDetails';
import { ReportForm } from './components/ReportForm';
import { RouteStats } from './components/RouteStats';
import { SavedDetails } from './components/SavedDetails';
import { SavedList } from './components/SavedList';
import { SaveForm } from './components/SaveForm';
import { TripList } from './components/TripList';
import { km } from './format';
import { download, toGpx } from './gpx';
import { LangContext, translate, type Key, type Lang } from './i18n';
import { loadSession, storeSession } from './session';

const PROFILES: Profile[] = ['city', 'mountain', 'cargo'];
const TRIP_KINDS: TripKind[] = ['loop', 'stop', 'to'];
const HILLS: Hills[] = ['flat', 'some', 'hilly'];

/** The tabs, and the moderators' queue (opened from the account bar, not a tab). */
type Mode = 'route' | 'trip' | 'presets' | 'saved' | 'moderation';
type Tab = Exclude<Mode, 'moderation'>;
const MODES: Tab[] = ['route', 'trip', 'presets', 'saved'];
const MODE_LABEL: Record<Tab, Key> = {
  route: 'modeRoute', trip: 'modeTrip', presets: 'modePresets', saved: 'modeSaved',
};
/** Obstacles are loaded this long after the map stops moving. */
const OBSTACLE_DELAY_MS = 300;

type PresetState =
  | { status: 'idle' }
  | { status: 'loading' }
  | { status: 'done'; feature: PresetFeature }
  | { status: 'error'; problem: Problem | null };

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
  // Kept apart, so that a look at the saved routes (or signing in to save) keeps the planned rides.
  const [routeResult, setRouteResult] = useState<Result>({ status: 'idle' });
  const [tripResult, setTripResult] = useState<Result>({ status: 'idle' });
  const [selected, setSelected] = useState(0);
  const [session, setSession] = useState<Session | null>(() => loadSession());
  const [authNote, setAuthNote] = useState<Key | null>(null);
  const [returnTo, setReturnTo] = useState<Mode | null>(null);
  const [savedShown, setSavedShown] = useState<SavedRoute | null>(null);
  const [presetList, setPresetList] = useState<PresetSummary[]>([]);
  const [presetId, setPresetId] = useState<number | null>(null);
  const [preset, setPreset] = useState<PresetState>({ status: 'idle' });
  const [bounds, setBounds] = useState<BBox | null>(null);
  const [obstacles, setObstacles] = useState<Obstacle[]>([]);
  const [obstacle, setObstacle] = useState<Obstacle | null>(null);
  const [reporting, setReporting] = useState(false);
  const [reportPoint, setReportPoint] = useState<LatLon | null>(null);
  const [reportSent, setReportSent] = useState(false);
  const [focus, setFocus] = useState<Line | null>(null);
  // Bumped when an obstacle may have changed: reloads the layer, the queue and the shown route.
  const [obstacleVersion, setObstacleVersion] = useState(0);
  const tripRequest = useRef<AbortController | null>(null);
  const t = (key: Key) => translate(lang, key);

  const planning = mode === 'route' || mode === 'trip';
  const needsSecondPoint = mode === 'route' || tripKind !== 'loop';
  const second = needsSecondPoint ? to : null;
  const result = mode === 'trip' ? tripResult : routeResult;

  useEffect(() => {
    localStorage.setItem('lang', lang);
    document.documentElement.lang = lang;
  }, [lang]);

  useEffect(() => storeSession(session), [session]);

  // A→B routes are fetched as soon as both points are known; trips only on "Plan" (they take seconds).
  useEffect(() => {
    if (!from || !to) {
      setRouteResult({ status: 'idle' });
      return;
    }
    const controller = new AbortController();
    setRouteResult({ status: 'loading' });
    fetchRoute(from, to, { profile, pushing }, controller.signal)
      .then((route) => setRouteResult({ status: 'done', routes: [route] }))
      .catch((error: unknown) => {
        if (!controller.signal.aborted) setRouteResult({ status: 'error', problem: problemOf(error) });
      });
    return () => controller.abort();
  }, [from, to, profile, pushing, obstacleVersion]);

  useEffect(() => {
    if (!bounds) return;
    const controller = new AbortController();
    const timer = setTimeout(() => {
      listObstacles(bounds, controller.signal)
        .then(setObstacles)
        .catch(() => { /* the layer is a help, not essential: keep the last one */ });
    }, OBSTACLE_DELAY_MS);
    return () => {
      clearTimeout(timer);
      controller.abort();
    };
  }, [bounds, obstacleVersion]);

  // Any change to a trip's inputs makes the shown (or still coming) trips outdated.
  useEffect(() => {
    tripRequest.current?.abort();
    setTripResult({ status: 'idle' });
  }, [from, to, profile, pushing, tripKind, tripKm, hills]);

  function planTrip() {
    if (!from || (needsSecondPoint && !to)) return;
    tripRequest.current?.abort();
    const controller = new AbortController();
    tripRequest.current = controller;
    setTripResult({ status: 'loading' });
    setSelected(0);
    fetchTrip({ from, other: second, kind: tripKind, km: tripKm, hills }, { profile, pushing }, controller.signal)
      .then((trips) => setTripResult({ status: 'done', routes: trips.features }))
      .catch((error: unknown) => {
        if (!controller.signal.aborted) setTripResult({ status: 'error', problem: problemOf(error) });
      });
  }

  function signedIn(next: Session) {
    setSession(next);
    setAuthNote(null);
    if (returnTo) setMode(returnTo);
    setReturnTo(null);
  }

  function signOut(note: Key | null = null) {
    setSession(null);
    setSavedShown(null);
    setAuthNote(note);
    setReporting(false);
    if (mode === 'moderation') setMode('route');
  }

  function startReport() {
    if (!session) {
      askToSignIn();
      return;
    }
    setObstacle(null);
    setReportSent(false);
    setReportPoint(null);
    setReporting(true);
  }

  function reported(created: Obstacle) {
    setReporting(false);
    setReportPoint(null);
    setReportSent(true);
    setObstacle(created);
    setObstacleVersion((v) => v + 1);
  }

  function obstacleChanged(changed: Obstacle) {
    setObstacle(changed);
    setObstacleVersion((v) => v + 1);
  }

  function showObstacle(shown: Obstacle) {
    setObstacle(shown);
    const at: Position = [shown.lon, shown.lat];
    setFocus({ geometry: { type: 'LineString', coordinates: [at, at] } });
  }

  /** The token was refused (expired, or the server's key changed). */
  function sessionExpired() {
    signOut('auth.expired');
  }

  function askToSignIn() {
    setReturnTo(mode);
    setMode('saved');
  }

  async function save(route: RouteFeature, name: string) {
    if (!session) return;
    try {
      await saveRoute(session.token, toSaveRequest(route, name, mode === 'trip' && tripKind === 'stop' ? to : null));
    } catch (error) {
      if (error instanceof ApiError && error.unauthorized) sessionExpired();
      throw error;
    }
  }

  /** A saved A→B route back in the planner, routed again (that brings back the elevation profile). */
  function openInPlanner(route: SavedRoute) {
    const line = route.geometry?.coordinates ?? [];
    if (line.length < 2) return;
    setFrom(latLon(line[0]));
    setTo(latLon(line[line.length - 1]));
    setProfile(route.profile);
    setPushing(route.pushing);
    setMode('route');
  }

  // The chosen preset with its line and elevation; the list itself has no lines.
  useEffect(() => {
    if (presetId === null) {
      setPreset({ status: 'idle' });
      return;
    }
    const controller = new AbortController();
    setPreset({ status: 'loading' });
    getPreset(presetId, controller.signal)
      .then((feature) => setPreset({ status: 'done', feature }))
      .catch((error: unknown) => {
        if (!controller.signal.aborted) setPreset({ status: 'error', problem: problemOf(error) });
      });
    return () => controller.abort();
  }, [presetId]);

  function changeMode(next: Mode) {
    setReturnTo(null);
    setMode(next);
  }

  function pick(point: LatLon) {
    if (reporting) {
      setReportPoint(point);
      return;
    }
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
  const shownIndex = mode === 'trip' ? Math.min(selected, routes.length - 1) : 0;
  const shown = planning ? routes[shownIndex] : undefined;
  const canPlan = from !== null && (!needsSecondPoint || to !== null) && tripKm > 0 && tripKm <= 300;
  // On "Catalogue" and "Saved" the map only shows the opened route.
  const viewedLine = useMemo<Line[]>(() => {
    const geometry = mode === 'saved' ? savedShown?.geometry
      : mode === 'presets' && preset.status === 'done' ? preset.feature.geometry : undefined;
    return geometry ? [{ geometry }] : [];
  }, [mode, savedShown, preset]);
  const viewedStart = useMemo(() => ends(viewedLine[0], 0), [viewedLine]);
  const viewedEnd = useMemo(() => ends(viewedLine[0], -1), [viewedLine]);
  // With no preset opened, the map shows where every listed preset starts.
  const spotsLine = useMemo<Line | null>(() => (mode === 'presets' && presetList.length > 1
    ? { geometry: { type: 'LineString', coordinates: presetList.map((p) => p.start) } }
    : null), [mode, presetList]);
  const obstacleDots = useMemo<ObstacleDot[]>(() => {
    const dots: ObstacleDot[] = obstacles.map((o) => ({
      id: o.id, lat: o.lat, lon: o.lon, status: o.status, selected: o.id === obstacle?.id,
    }));
    if (reporting && reportPoint) dots.push({ id: -1, ...reportPoint, status: 'NEW', selected: true });
    return dots;
  }, [obstacles, obstacle, reporting, reportPoint]);
  const spots = useMemo<Spot[]>(() => (mode !== 'presets' ? [] : presetList.map((p) => ({
    id: p.id, lon: p.start[0], lat: p.start[1], selected: p.id === presetId,
  }))), [mode, presetList, presetId]);
  const defaultName = shown
    ? `${t(mode === 'trip' ? `tripKind.${tripKind}` : 'routeName.route')} ${km(shown.properties.distanceM, lang)}`
    : '';

  return (
    <LangContext.Provider value={lang}>
      <div className="app">
        <aside className="panel">
          <header>
            <h1>VeloRoute</h1>
            <div className="header-links">
              {!session && (
                <button type="button" className="link" onClick={() => changeMode('saved')}>{t('signIn')}</button>
              )}
              <button type="button" className="link" onClick={() => setLang(lang === 'bg' ? 'en' : 'bg')}>
                {t('language')}
              </button>
            </div>
          </header>
          {session && (
            <div className="account-bar">
              {session.user.role === 'MODERATOR' && (
                <button type="button" className="link" onClick={() => changeMode('moderation')}>{t('moderation')}</button>
              )}
              <span className="user" title={session.user.email}>👤 {session.user.username}</span>
              <button type="button" className="link" onClick={() => signOut()}>{t('signOut')}</button>
            </div>
          )}
          <p className="tagline">{t('tagline')}</p>

          <div className="tabs" role="tablist">
            {MODES.map((m) => (
              <button key={m} type="button" role="tab" aria-selected={mode === m}
                className={mode === m ? 'tab active' : 'tab'} onClick={() => changeMode(m)}>
                {t(MODE_LABEL[m])}
              </button>
            ))}
          </div>

          {reporting && session && (
            <ReportForm point={reportPoint} token={session.token} onSent={reported}
              onCancel={() => { setReporting(false); setReportPoint(null); }} onUnauthorized={sessionExpired} />
          )}
          {reportSent && !reporting && <p className="ok" role="status">✓ {t('reportSent')}</p>}
          {obstacle && !reporting && (
            <ObstacleCard key={obstacle.id} obstacle={obstacle} lang={lang} session={session}
              onClose={() => { setObstacle(null); setReportSent(false); }} onChanged={obstacleChanged}
              onSignIn={askToSignIn} onUnauthorized={sessionExpired} />
          )}

          {mode === 'moderation' && session && (
            <ModerationQueue token={session.token} lang={lang} version={obstacleVersion} onShow={showObstacle}
              onChanged={obstacleChanged} onUnauthorized={sessionExpired} />
          )}

          {mode === 'presets' && (
            presetId === null ? (
              <PresetCatalogue lang={lang} selectedId={presetId} onSelect={setPresetId} onList={setPresetList} />
            ) : (
              <>
                {preset.status === 'loading' && <p className="status">{t('loading')}</p>}
                {preset.status === 'error' && (
                  <div className="error" role="alert">
                    <p>{preset.problem?.detail ?? t('networkError')}</p>
                    <button type="button" onClick={() => setPresetId(null)}>{t('backToList')}</button>
                  </div>
                )}
                {preset.status === 'done' && (
                  <PresetDetails preset={preset.feature} lang={lang} session={session}
                    onBack={() => setPresetId(null)} onSignIn={askToSignIn} onUnauthorized={sessionExpired} />
                )}
              </>
            )
          )}

          {mode === 'saved' && (
            session ? (
              <>
                <SavedList token={session.token} lang={lang} shownId={savedShown?.id ?? null}
                  onShow={setSavedShown} onUnauthorized={sessionExpired} />
                {savedShown && (
                  <SavedDetails route={savedShown} lang={lang} onOpenInPlanner={openInPlanner} />
                )}
              </>
            ) : (
              <AccountForms note={t(authNote ?? 'auth.why')} onSignedIn={signedIn} />
            )
          )}

          {planning && (
          <>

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
          {!reporting && (
            <button type="button" className="link report-link" onClick={startReport}>⚠ {t('reportObstacle')}</button>
          )}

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
              <SaveForm key={`${mode}-${shownIndex}-${shown.properties.distanceM}-${String(from.lat)}`}
                defaultName={defaultName} signedIn={session !== null}
                onSave={(name) => save(shown, name)} onSignIn={askToSignIn} />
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
          </>
          )}
        </aside>
        <main className="map-area">
          {/* One map for all tabs. */}
          <MapView
            from={planning ? from : viewedStart}
            to={planning ? second : viewedEnd}
            toColor={planning ? secondColor(mode, tripKind) : undefined}
            routes={planning ? routes : viewedLine}
            selected={planning ? shownIndex : 0}
            editable={planning}
            fitTo={mode === 'moderation' ? focus
              : planning ? null : (viewedLine[0] ?? (presetId === null ? spotsLine : null))}
            spots={spots} onSpot={setPresetId}
            obstacles={obstacleDots} onBounds={setBounds}
            onObstacle={(id) => {
              const found = obstacles.find((o) => o.id === id);
              if (found) {
                setObstacle(found);
                setReportSent(false);
              }
            }}
            onPick={pick} onMoveFrom={setFrom} onMoveTo={setTo} />
        </main>
      </div>
    </LangContext.Provider>
  );
}

function secondColor(mode: Mode, kind: TripKind): string {
  return mode === 'trip' && kind === 'stop' ? '#d97706' : '#dc2626';
}

function latLon(position: Position): LatLon {
  return { lat: position[1], lon: position[0] };
}

/** First (index 0) or last (index -1) point of a line. */
function ends(route: Line | undefined, index: 0 | -1): LatLon | null {
  const line = route?.geometry.coordinates ?? [];
  if (line.length < 2) return null;
  return latLon(index === 0 ? line[0] : line[line.length - 1]);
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
