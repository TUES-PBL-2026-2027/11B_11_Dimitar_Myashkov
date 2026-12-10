import { useEffect, useState } from 'react';
import { listPresets } from '../api/client';
import type { Difficulty, LatLon, PresetFilter, PresetSummary } from '../api/types';
import { km, metres } from '../format';
import { useT, type Lang } from '../i18n';

const DIFFICULTIES: Difficulty[] = ['EASY', 'MEDIUM', 'HARD'];
const RADII = [2, 5, 10, 25];

interface Props {
  lang: Lang;
  selectedId: number | null;
  onSelect: (id: number) => void;
  /** the presets now listed, for their start points on the map */
  onList: (presets: PresetSummary[]) => void;
}

type State =
  | { status: 'loading' }
  | { status: 'done'; presets: PresetSummary[] }
  | { status: 'error' };

type Location =
  | { status: 'off' }
  | { status: 'locating' }
  | { status: 'on'; point: LatLon }
  | { status: 'failed' };

/** The catalogue of preset routes with its filters: difficulty, length and distance from the user. */
export function PresetCatalogue({ lang, selectedId, onSelect, onList }: Props) {
  const t = useT();
  const [difficulties, setDifficulties] = useState<Difficulty[]>([]);
  const [minKm, setMinKm] = useState('');
  const [maxKm, setMaxKm] = useState('');
  const [location, setLocation] = useState<Location>({ status: 'off' });
  const [radiusKm, setRadiusKm] = useState(10);
  const [state, setState] = useState<State>({ status: 'loading' });

  const near = location.status === 'on' ? location.point : null;
  const filtered = difficulties.length > 0 || minKm !== '' || maxKm !== '' || near !== null;

  useEffect(() => {
    const filter: PresetFilter = { difficulties, minKm: number(minKm), maxKm: number(maxKm), near, radiusKm };
    const controller = new AbortController();
    setState({ status: 'loading' });
    listPresets(filter, controller.signal)
      .then((presets) => {
        setState({ status: 'done', presets });
        onList(presets);
      })
      .catch(() => {
        if (!controller.signal.aborted) setState({ status: 'error' });
      });
    return () => controller.abort();
    // onList is a new function on every render of the parent; the filter is what matters.
  }, [difficulties, minKm, maxKm, near, radiusKm]);

  function toggle(difficulty: Difficulty) {
    setDifficulties((current) => current.includes(difficulty)
      ? current.filter((d) => d !== difficulty)
      : DIFFICULTIES.filter((d) => d === difficulty || current.includes(d)));
  }

  function locate(on: boolean) {
    if (!on) {
      setLocation({ status: 'off' });
      return;
    }
    if (!('geolocation' in navigator)) {
      setLocation({ status: 'failed' });
      return;
    }
    setLocation({ status: 'locating' });
    navigator.geolocation.getCurrentPosition(
      (position) => setLocation({ status: 'on', point: { lat: position.coords.latitude, lon: position.coords.longitude } }),
      () => setLocation({ status: 'failed' }),
      { enableHighAccuracy: false, timeout: 10_000, maximumAge: 60_000 },
    );
  }

  return (
    <div className="catalogue">
      <p className="hint">{t('catalogueHint')}</p>
      <div className="filters">
        <div className="chips" role="group" aria-label={t('difficulty')}>
          {DIFFICULTIES.map((d) => (
            <button key={d} type="button" aria-pressed={difficulties.includes(d)}
              className={`chip difficulty-${d.toLowerCase()}${difficulties.includes(d) ? ' on' : ''}`}
              onClick={() => toggle(d)}>
              {t(`difficulty.${d}`)}
            </button>
          ))}
        </div>
        <div className="km-range">
          <label className="field">
            {t('minKm')}
            <input type="number" min={0} step={1} value={minKm} onChange={(e) => setMinKm(e.target.value)} />
          </label>
          <label className="field">
            {t('maxKm')}
            <input type="number" min={1} step={1} value={maxKm} onChange={(e) => setMaxKm(e.target.value)} />
          </label>
        </div>
        <div className="near">
          <label className="check">
            <input type="checkbox" checked={location.status === 'on' || location.status === 'locating'}
              onChange={(e) => locate(e.target.checked)} />
            {t('nearMe')}
          </label>
          {location.status === 'on' && (
            <label className="radius">
              {t('within')}{' '}
              <select value={radiusKm} onChange={(e) => setRadiusKm(Number(e.target.value))}>
                {RADII.map((r) => <option key={r} value={r}>{km(r * 1000, lang)}</option>)}
              </select>
            </label>
          )}
        </div>
        {location.status === 'locating' && <p className="hint small">{t('locating')}</p>}
        {location.status === 'failed' && <p className="hint small">{t('noLocation')}</p>}
      </div>

      {state.status === 'loading' && <p className="status">{t('loading')}</p>}
      {state.status === 'error' && <p className="error" role="alert">{t('networkError')}</p>}
      {state.status === 'done' && state.presets.length === 0 && (
        <p className="hint">{t(filtered ? 'presetsNone' : 'catalogueEmpty')}</p>
      )}
      {state.status === 'done' && state.presets.length > 0 && (
        <ul className="presets">
          {state.presets.map((p) => (
            <li key={p.id}>
              <button type="button" className={p.id === selectedId ? 'preset selected' : 'preset'}
                aria-pressed={p.id === selectedId} onClick={() => onSelect(p.id)}>
                <span className="preset-name">{p.name}</span>
                <span className={`badge difficulty-${p.difficulty.toLowerCase()}`}>{t(`difficulty.${p.difficulty}`)}</span>
                <span className="preset-detail">
                  {km(p.distanceM, lang)} · ↗ {metres(p.ascentM, lang)}
                  {p.area ? ` · ${p.area}` : ''}
                  {p.fromYouM !== undefined ? ` · ${km(p.fromYouM, lang)} ${t('fromYou')}` : ''}
                </span>
                <span className="preset-stars">
                  {p.averageStars !== undefined ? `★ ${p.averageStars.toLocaleString(lang === 'bg' ? 'bg-BG' : 'en-GB')} (${p.ratings})` : ''}
                </span>
              </button>
            </li>
          ))}
        </ul>
      )}
    </div>
  );
}

/** A km input: empty or not a positive number means "no limit". */
function number(text: string): number | null {
  const value = Number(text);
  return text.trim() === '' || !Number.isFinite(value) || value < 0 ? null : value;
}
