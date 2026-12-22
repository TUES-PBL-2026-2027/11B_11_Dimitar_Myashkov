import { useState, type FormEvent } from 'react';
import { ApiError, reportObstacle } from '../api/client';
import type { LatLon, Obstacle, ObstacleType } from '../api/types';
import { useT, type Key } from '../i18n';

const TYPES: ObstacleType[] = ['STAIRS', 'CONSTRUCTION', 'CLOSED_PATH', 'HIGH_KERB', 'OTHER'];

interface Props {
  /** where the obstacle is; null until the user clicks the map */
  point: LatLon | null;
  token: string;
  onSent: (obstacle: Obstacle) => void;
  onCancel: () => void;
  onUnauthorized: () => void;
}

/** Reporting an obstacle: a click on the map, its kind and an optional description. */
export function ReportForm({ point, token, onSent, onCancel, onUnauthorized }: Props) {
  const t = useT();
  const [type, setType] = useState<ObstacleType>('CONSTRUCTION');
  const [description, setDescription] = useState('');
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState<{ key: Key } | { text: string } | null>(null);

  async function submit(event: FormEvent) {
    event.preventDefault();
    if (!point) return;
    setBusy(true);
    setError(null);
    try {
      onSent(await reportObstacle(token, { lat: point.lat, lon: point.lon, type, description: description.trim() || null }));
    } catch (e) {
      if (e instanceof ApiError && e.unauthorized) onUnauthorized();
      else if (e instanceof ApiError && e.problem.status === 429) setError({ key: 'tooManyReports' });
      else if (e instanceof ApiError && e.problem.detail) setError({ text: e.problem.detail });
      else setError({ key: 'networkError' });
    } finally {
      setBusy(false);
    }
  }

  return (
    <form className="report-form" onSubmit={submit}>
      <h2>⚠ {t('reportObstacle')}</h2>
      <p className={point ? 'hint small' : 'hint'}>
        {point ? `${point.lat.toFixed(5)}, ${point.lon.toFixed(5)}` : t('reportHowTo')}
      </p>
      <label className="field">
        {t('obstacleType')}
        <select value={type} onChange={(e) => setType(e.target.value as ObstacleType)}>
          {TYPES.map((k) => <option key={k} value={k}>{t(`obstacle.${k}`)}</option>)}
        </select>
      </label>
      <label className="field">
        {t('obstacleDescription')}
        <textarea value={description} maxLength={1000} rows={2} onChange={(e) => setDescription(e.target.value)} />
      </label>
      {error && <p className="error" role="alert">{'key' in error ? t(error.key) : error.text}</p>}
      <div className="buttons">
        <button type="submit" className="primary" disabled={!point || busy}>{t('send')}</button>
        <button type="button" onClick={onCancel}>{t('cancel')}</button>
      </div>
    </form>
  );
}
