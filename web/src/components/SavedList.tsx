import { useEffect, useState } from 'react';
import { ApiError, deleteSaved, getSaved, listSaved } from '../api/client';
import type { SavedRoute, TripMode } from '../api/types';
import { km } from '../format';
import { useT, type Key, type Lang } from '../i18n';

interface Props {
  token: string;
  lang: Lang;
  /** the route shown on the map, if any */
  shownId: number | null;
  onShow: (route: SavedRoute | null) => void;
  /** the token was refused: sign out */
  onUnauthorized: () => void;
}

const TRIP_LABEL: Record<TripMode, Key> = {
  A_TO_B: 'tripKind.to',
  ROUND_TRIP: 'tripKind.stop',
  LOOP: 'tripKind.loop',
};

type State =
  | { status: 'loading' }
  | { status: 'done'; routes: SavedRoute[] }
  | { status: 'error' };

/** The signed-in user's saved routes and rides, newest first. */
export function SavedList({ token, lang, shownId, onShow, onUnauthorized }: Props) {
  const t = useT();
  const [state, setState] = useState<State>({ status: 'loading' });
  const [busyId, setBusyId] = useState<number | null>(null);

  useEffect(() => {
    const controller = new AbortController();
    setState({ status: 'loading' });
    listSaved(token, controller.signal)
      .then((routes) => setState({ status: 'done', routes }))
      .catch((error: unknown) => {
        if (controller.signal.aborted) return;
        if (error instanceof ApiError && error.unauthorized) onUnauthorized();
        else setState({ status: 'error' });
      });
    return () => controller.abort();
    // Only a new token reloads the list; onUnauthorized is a new function on every render of the parent.
  }, [token]);

  function handle(error: unknown) {
    if (error instanceof ApiError && error.unauthorized) onUnauthorized();
    else setState({ status: 'error' });
  }

  async function show(route: SavedRoute) {
    setBusyId(route.id);
    try {
      onShow(await getSaved(token, route.id));
    } catch (error) {
      handle(error);
    } finally {
      setBusyId(null);
    }
  }

  async function remove(route: SavedRoute) {
    if (!window.confirm(`${t('confirmDelete')} „${route.name}“?`)) return;
    setBusyId(route.id);
    try {
      await deleteSaved(token, route.id);
      if (route.id === shownId) onShow(null);
      setState((s) => (s.status === 'done' ? { status: 'done', routes: s.routes.filter((r) => r.id !== route.id) } : s));
    } catch (error) {
      handle(error);
    } finally {
      setBusyId(null);
    }
  }

  if (state.status === 'loading') return <p className="status">{t('loading')}</p>;
  if (state.status === 'error') return <p className="error" role="alert">{t('networkError')}</p>;
  if (state.routes.length === 0) return <p className="hint">{t('savedEmpty')}</p>;

  const date = new Intl.DateTimeFormat(lang === 'bg' ? 'bg-BG' : 'en-GB', { dateStyle: 'medium' });
  return (
    <ul className="saved">
      {state.routes.map((route) => (
        <li key={route.id} className={route.id === shownId ? 'saved-item shown' : 'saved-item'}>
          <div className="saved-text">
            <strong>{route.name}</strong>
            <span className="saved-detail">
              {km(route.distanceM, lang)} · {t(route.trip ? TRIP_LABEL[route.trip.mode] : 'savedKind.route')}
              {' · '}{t(`profile.${route.profile}`)} · {date.format(new Date(route.createdAt))}
            </span>
          </div>
          <div className="saved-actions">
            <button type="button" disabled={busyId === route.id} onClick={() => show(route)}>{t('show')}</button>
            <button type="button" className="danger" disabled={busyId === route.id} onClick={() => remove(route)}>
              {t('delete')}
            </button>
          </div>
        </li>
      ))}
    </ul>
  );
}
