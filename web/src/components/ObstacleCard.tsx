import { useState } from 'react';
import { ApiError, reviewObstacle, voteObstacle } from '../api/client';
import type { Obstacle, Session } from '../api/types';
import { useT, type Key, type Lang } from '../i18n';

interface Props {
  obstacle: Obstacle;
  lang: Lang;
  session: Session | null;
  onClose: () => void;
  /** the report after a vote or a moderator's decision */
  onChanged: (obstacle: Obstacle) => void;
  onSignIn: () => void;
  onUnauthorized: () => void;
}

/** One reported obstacle: what and where, its votes, and what the user (or a moderator) can do. */
export function ObstacleCard({ obstacle, lang, session, onClose, onChanged, onSignIn, onUnauthorized }: Props) {
  const t = useT();
  const [busy, setBusy] = useState(false);
  const [note, setNote] = useState<{ key: Key; error: boolean } | null>(null);
  const moderator = session?.user.role === 'MODERATOR';
  const date = new Intl.DateTimeFormat(lang === 'bg' ? 'bg-BG' : 'en-GB', { dateStyle: 'medium' });

  async function run(action: (token: string) => Promise<Obstacle>, done: Key | null) {
    if (!session) return;
    setBusy(true);
    setNote(null);
    try {
      onChanged(await action(session.token));
      if (done) setNote({ key: done, error: false });
    } catch (error) {
      if (error instanceof ApiError && error.unauthorized) onUnauthorized();
      else if (error instanceof ApiError && error.problem.status === 409) setNote({ key: 'ownReport', error: true });
      else setNote({ key: 'networkError', error: true });
    } finally {
      setBusy(false);
    }
  }

  return (
    <section className={`obstacle-card status-${obstacle.status.toLowerCase()}`} aria-label={t(`obstacle.${obstacle.type}`)}>
      <header>
        <strong>⚠ {t(`obstacle.${obstacle.type}`)}</strong>
        <button type="button" className="link" aria-label={t('close')} onClick={onClose}>✕</button>
      </header>
      <p className="obstacle-status">{t(`obstacleStatus.${obstacle.status}`)}</p>
      {obstacle.description && <p className="description">{obstacle.description}</p>}
      <p className="hint small">
        {date.format(new Date(obstacle.createdAt))} · {t('votes')}: 👍 {obstacle.stillThere} · 👎 {obstacle.gone}
      </p>
      {!session && (
        <button type="button" className="secondary" onClick={onSignIn}>{t('signInToReport')}</button>
      )}
      {session && obstacle.status !== 'RESOLVED' && (
        <div className="buttons">
          <button type="button" disabled={busy}
            onClick={() => void run((token) => voteObstacle(token, obstacle.id, true), 'voteThanks')}>
            👍 {t('stillThere')}
          </button>
          <button type="button" disabled={busy}
            onClick={() => void run((token) => voteObstacle(token, obstacle.id, false), 'voteThanks')}>
            👎 {t('gone')}
          </button>
        </div>
      )}
      {moderator && (
        <div className="buttons moderator">
          {obstacle.status === 'PENDING' && (
            <>
              <button type="button" className="primary" disabled={busy}
                onClick={() => void run((token) => reviewObstacle(token, obstacle.id, 'ACTIVE'), null)}>
                {t('approve')}
              </button>
              <button type="button" className="danger" disabled={busy}
                onClick={() => void run((token) => reviewObstacle(token, obstacle.id, 'RESOLVED'), null)}>
                {t('reject')}
              </button>
            </>
          )}
          {obstacle.status === 'ACTIVE' && (
            <button type="button" disabled={busy}
              onClick={() => void run((token) => reviewObstacle(token, obstacle.id, 'RESOLVED'), null)}>
              {t('closeObstacle')}
            </button>
          )}
          {obstacle.status === 'RESOLVED' && (
            <button type="button" disabled={busy}
              onClick={() => void run((token) => reviewObstacle(token, obstacle.id, 'ACTIVE'), null)}>
              {t('reopen')}
            </button>
          )}
        </div>
      )}
      {note && <p className={note.error ? 'error' : 'ok'} role={note.error ? 'alert' : 'status'}>{t(note.key)}</p>}
    </section>
  );
}
