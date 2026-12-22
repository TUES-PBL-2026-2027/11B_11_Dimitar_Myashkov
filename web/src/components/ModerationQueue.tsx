import { useEffect, useState } from 'react';
import { ApiError, obstacleQueue, reviewObstacle } from '../api/client';
import type { Obstacle } from '../api/types';
import { useT, type Lang } from '../i18n';

interface Props {
  token: string;
  lang: Lang;
  /** changes whenever a report may have changed elsewhere, to load the queue again */
  version: number;
  onShow: (obstacle: Obstacle) => void;
  onChanged: (obstacle: Obstacle) => void;
  onUnauthorized: () => void;
}

/** The moderator's queue: reports waiting for a decision, oldest first. */
export function ModerationQueue({ token, lang, version, onShow, onChanged, onUnauthorized }: Props) {
  const t = useT();
  const [queue, setQueue] = useState<Obstacle[] | null>(null);
  const [failed, setFailed] = useState(false);
  const [busyId, setBusyId] = useState<number | null>(null);
  const date = new Intl.DateTimeFormat(lang === 'bg' ? 'bg-BG' : 'en-GB', { dateStyle: 'medium', timeStyle: 'short' });

  useEffect(() => {
    const controller = new AbortController();
    obstacleQueue(token, controller.signal)
      .then((loaded) => {
        setQueue(loaded);
        setFailed(false);
      })
      .catch((error: unknown) => {
        if (controller.signal.aborted) return;
        if (error instanceof ApiError && error.unauthorized) onUnauthorized();
        else setFailed(true);
      });
    return () => controller.abort();
    // Reloaded for a new token or version; onUnauthorized changes on every render of the parent.
  }, [token, version]);

  async function decide(obstacle: Obstacle, status: 'ACTIVE' | 'RESOLVED') {
    setBusyId(obstacle.id);
    try {
      const updated = await reviewObstacle(token, obstacle.id, status);
      setQueue((current) => current?.filter((o) => o.id !== obstacle.id) ?? null);
      onChanged(updated);
    } catch (error) {
      if (error instanceof ApiError && error.unauthorized) onUnauthorized();
      else setFailed(true);
    } finally {
      setBusyId(null);
    }
  }

  return (
    <section className="moderation">
      <h2>{t('moderation')}</h2>
      {failed && <p className="error" role="alert">{t('networkError')}</p>}
      {queue === null && !failed && <p className="status">{t('loading')}</p>}
      {queue?.length === 0 && <p className="hint">{t('queueEmpty')}</p>}
      {queue && queue.length > 0 && (
        <ul className="queue">
          {queue.map((o) => (
            <li key={o.id} className="queue-item">
              <strong>⚠ {t(`obstacle.${o.type}`)}</strong>
              {o.description && <p className="description">{o.description}</p>}
              <span className="hint small">
                {date.format(new Date(o.createdAt))}
                {o.reportedBy ? ` · ${t('reportedBy')} ${o.reportedBy}` : ''} · 👍 {o.stillThere} · 👎 {o.gone}
              </span>
              <div className="buttons">
                <button type="button" onClick={() => onShow(o)}>{t('showOnMap')}</button>
                <button type="button" className="primary" disabled={busyId === o.id}
                  onClick={() => void decide(o, 'ACTIVE')}>{t('approve')}</button>
                <button type="button" className="danger" disabled={busyId === o.id}
                  onClick={() => void decide(o, 'RESOLVED')}>{t('reject')}</button>
              </div>
            </li>
          ))}
        </ul>
      )}
    </section>
  );
}
