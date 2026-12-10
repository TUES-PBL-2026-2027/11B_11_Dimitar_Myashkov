import type { RouteProperties } from '../api/types';
import { duration, grade, km, metres, percent } from '../format';
import { useT, type Lang } from '../i18n';

interface Props {
  stats: RouteProperties;
  lang: Lang;
}

/** The numbers of a route: length, time, climb, surfaces, pushing and difficulty. */
export function RouteStats({ stats, lang }: Props) {
  const t = useT();
  const rows: [string, string][] = [
    [t('distance'), km(stats.distanceM, lang)],
    [t('time'), duration(stats.distanceM, lang)],
    [t('ascent'), metres(stats.ascentM, lang)],
    [t('descent'), metres(stats.descentM, lang)],
    [t('maxGrade'), grade(stats.maxGrade, lang)],
    [t('bikeInfra'), percent(stats.bikeInfraShare, lang)],
    [t('unpaved'), percent(stats.unevenShare, lang)],
  ];
  if (stats.pushingM > 0) {
    rows.push([t('pushed'), metres(stats.pushingM, lang)]);
  }
  return (
    <div className="stats">
      <div className="badges">
        <span className={`badge difficulty-${stats.difficulty.toLowerCase()}`}>
          {t('difficulty')}: {t(`difficulty.${stats.difficulty}`)}
        </span>
        <span className="badge no-stairs">✓ {t('noStairs')}</span>
      </div>
      <dl>
        {rows.map(([label, value]) => (
          <div key={label} className="row">
            <dt>{label}</dt>
            <dd>{value}</dd>
          </div>
        ))}
      </dl>
    </div>
  );
}
