import type { SavedRoute } from '../api/types';
import { duration, km, metres } from '../format';
import { download, toGpx } from '../gpx';
import { useT, type Lang } from '../i18n';

interface Props {
  route: SavedRoute;
  lang: Lang;
  /** route it again in the A→B planner (plain routes only; a ride would come out different) */
  onOpenInPlanner: (route: SavedRoute) => void;
}

/** What is stored for a saved route: its numbers, its line as GPX, and the way back to the planner. */
export function SavedDetails({ route, lang, onOpenInPlanner }: Props) {
  const t = useT();
  const rows: [string, string][] = [
    [t('distance'), km(route.distanceM, lang)],
    [t('time'), duration(route.distanceM, lang)],
    [t('ascent'), metres(route.ascentM, lang)],
    [t('descent'), metres(route.descentM, lang)],
    [t('bike'), t(`profile.${route.profile}`)],
  ];
  if (route.trip) {
    rows.push([t('targetLength'), km(route.trip.km * 1000, lang)]);
    rows.push([t('hills'), t(`hills.${route.trip.hills}`)]);
  }
  const geometry = route.geometry;
  return (
    <div className="stats saved-details">
      <h2>{route.name}</h2>
      <dl>
        {rows.map(([label, value]) => (
          <div key={label} className="row">
            <dt>{label}</dt>
            <dd>{value}</dd>
          </div>
        ))}
      </dl>
      <div className="buttons">
        {geometry && (
          <button type="button" className="button"
            onClick={() => download(toGpx({ geometry }, route.name), `${fileName(route.name)}.gpx`, 'application/gpx+xml')}>
            ⬇ {t('gpx')}
          </button>
        )}
        {!route.trip && geometry && (
          <button type="button" className="button secondary" onClick={() => onOpenInPlanner(route)}>
            {t('openInPlanner')}
          </button>
        )}
      </div>
    </div>
  );
}

/** A safe file name from the route's name (Cyrillic kept). */
export function fileName(name: string): string {
  const cleaned = name.trim().replace(/[\\/:*?"<>|\s]+/g, '-').replace(/^-+|-+$/g, '');
  return cleaned.slice(0, 60) || 'veloroute';
}
