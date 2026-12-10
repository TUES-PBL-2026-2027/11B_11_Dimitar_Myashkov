import type { RouteFeature } from '../api/types';
import { km } from '../format';
import { useT, type Lang } from '../i18n';

interface Props {
  trips: RouteFeature[];
  selected: number;
  lang: Lang;
  onSelect: (index: number) => void;
}

/** The trip alternatives, best first; the chosen one is drawn on the map. */
export function TripList({ trips, selected, lang, onSelect }: Props) {
  const t = useT();
  return (
    <ol className="trips">
      {trips.map((trip, index) => {
        const p = trip.properties;
        return (
          <li key={index}>
            <button
              type="button"
              className={index === selected ? 'trip selected' : 'trip'}
              aria-pressed={index === selected}
              onClick={() => onSelect(index)}
            >
              <span className="trip-title">{t('option')} {index + 1}</span>
              <span className="trip-km">{km(p.distanceM, lang)}</span>
              <span className="trip-detail">
                {Math.round(p.trip?.climbPerKm ?? 0)} {t('climbPerKm')} · {t(`difficulty.${p.difficulty}`)}
              </span>
            </button>
          </li>
        );
      })}
    </ol>
  );
}
