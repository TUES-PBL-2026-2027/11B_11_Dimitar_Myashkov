import { useEffect, useState, type FormEvent } from 'react';
import { ApiError, deleteRating, getRatings, ratePreset } from '../api/client';
import type { PresetFeature, Ratings, Session } from '../api/types';
import { download, toGpx } from '../gpx';
import { useT, type Lang } from '../i18n';
import { ElevationChart } from './ElevationChart';
import { RouteStats } from './RouteStats';
import { fileName } from './SavedDetails';

interface Props {
  preset: PresetFeature;
  lang: Lang;
  session: Session | null;
  onBack: () => void;
  onSignIn: () => void;
  /** the token was refused: sign out */
  onUnauthorized: () => void;
}

/** One preset route: what it is, its numbers and elevation, GPX, and what riders thought of it. */
export function PresetDetails({ preset, lang, session, onBack, onSignIn, onUnauthorized }: Props) {
  const t = useT();
  const info = preset.properties.preset;
  return (
    <div className="preset-details">
      <button type="button" className="link" onClick={onBack}>{t('backToList')}</button>
      <h2 className="preset-title">{info.name}</h2>
      {info.area && <p className="hint small area">{info.area}</p>}
      {info.description && <p className="description">{info.description}</p>}
      <RouteStats stats={preset.properties} lang={lang} />
      <h2>{t('elevation')}</h2>
      <ElevationChart profile={preset.properties.elevationProfile} />
      <button type="button" className="button"
        onClick={() => download(toGpx(preset, info.name), `${fileName(info.name)}.gpx`, 'application/gpx+xml')}>
        ⬇ {t('gpx')}
      </button>
      <PresetRatings key={info.id} presetId={info.id} lang={lang} session={session} onSignIn={onSignIn}
        onUnauthorized={onUnauthorized} />
    </div>
  );
}

function PresetRatings({ presetId, lang, session, onSignIn, onUnauthorized }: {
  presetId: number;
  lang: Lang;
  session: Session | null;
  onSignIn: () => void;
  onUnauthorized: () => void;
}) {
  const t = useT();
  const [ratings, setRatings] = useState<Ratings | null>(null);
  const [failed, setFailed] = useState(false);
  const [version, setVersion] = useState(0);

  useEffect(() => {
    const controller = new AbortController();
    getRatings(presetId, controller.signal)
      .then((loaded) => {
        setRatings(loaded);
        setFailed(false);
      })
      .catch(() => {
        if (!controller.signal.aborted) setFailed(true);
      });
    return () => controller.abort();
  }, [presetId, version]);

  const mine = session && ratings ? ratings.ratings.find((r) => r.username === session.user.username) : undefined;
  const date = new Intl.DateTimeFormat(lang === 'bg' ? 'bg-BG' : 'en-GB', { dateStyle: 'medium' });
  const number = (value: number) => value.toLocaleString(lang === 'bg' ? 'bg-BG' : 'en-GB');

  return (
    <section className="ratings">
      <h2>
        {t('ratings')}
        {ratings && ratings.averageStars !== undefined && (
          <span className="average"> ★ {number(ratings.averageStars)} ({ratings.count})</span>
        )}
      </h2>
      {failed && <p className="error" role="alert">{t('networkError')}</p>}
      {session ? (
        // Mounted once the ratings are known, so it starts from the user's own rating and keeps its state.
        ratings && (
          <RatingForm presetId={presetId} token={session.token}
            stars={mine?.stars ?? 0} comment={mine?.comment ?? ''} hasRating={mine !== undefined}
            onChanged={() => setVersion((v) => v + 1)} onUnauthorized={onUnauthorized} />
        )
      ) : (
        <button type="button" className="secondary" onClick={onSignIn}>☆ {t('signInToRate')}</button>
      )}
      {ratings && ratings.count === 0 && <p className="hint">{t('noRatings')}</p>}
      {ratings && ratings.ratings.length > 0 && (
        <ul className="rating-list">
          {ratings.ratings.map((r) => (
            <li key={r.username}>
              <span className="rating-head">
                <strong>{r.username}</strong>
                <span className="stars" aria-label={`${r.stars} ${t('stars')}`}>{'★'.repeat(r.stars)}{'☆'.repeat(5 - r.stars)}</span>
                <span className="hint small">{date.format(new Date(r.updatedAt))}</span>
              </span>
              {r.comment && <p>{r.comment}</p>}
            </li>
          ))}
        </ul>
      )}
    </section>
  );
}

function RatingForm({ presetId, token, stars: initialStars, comment: initialComment, hasRating, onChanged,
  onUnauthorized }: {
  presetId: number;
  token: string;
  stars: number;
  comment: string;
  hasRating: boolean;
  onChanged: () => void;
  onUnauthorized: () => void;
}) {
  const t = useT();
  const [stars, setStars] = useState(initialStars);
  const [comment, setComment] = useState(initialComment);
  const [status, setStatus] = useState<'idle' | 'saving' | 'saved' | 'error'>('idle');

  async function run(action: () => Promise<unknown>) {
    setStatus('saving');
    try {
      await action();
      setStatus('saved');
      onChanged();
    } catch (error) {
      if (error instanceof ApiError && error.unauthorized) onUnauthorized();
      setStatus('error');
    }
  }

  function submit(event: FormEvent) {
    event.preventDefault();
    if (stars > 0) void run(() => ratePreset(token, presetId, stars, comment));
  }

  return (
    <form className="rating-form" onSubmit={submit}>
      <span className="field-label">{t('yourRating')}</span>
      <div className="star-input" role="radiogroup" aria-label={t('yourRating')}>
        {[1, 2, 3, 4, 5].map((n) => (
          <button key={n} type="button" role="radio" aria-checked={stars === n} aria-label={`${n} ${t('stars')}`}
            className={n <= stars ? 'star on' : 'star'} onClick={() => setStars(n)}>
            {n <= stars ? '★' : '☆'}
          </button>
        ))}
      </div>
      <label className="field">
        {t('comment')}
        <textarea value={comment} maxLength={2000} rows={2} onChange={(e) => setComment(e.target.value)} />
      </label>
      <div className="buttons">
        <button type="submit" className="primary" disabled={stars === 0 || status === 'saving'}>{t('rate')}</button>
        {hasRating && (
          <button type="button" className="danger" disabled={status === 'saving'}
            onClick={() => void run(() => deleteRating(token, presetId))}>
            {t('deleteRating')}
          </button>
        )}
      </div>
      {status === 'saved' && hasRating && <p className="ok" role="status">✓ {t('rated')}</p>}
      {status === 'error' && <p className="error" role="alert">{t('saveFailed')}</p>}
    </form>
  );
}
