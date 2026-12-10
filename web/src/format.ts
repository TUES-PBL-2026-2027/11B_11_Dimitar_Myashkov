import type { Lang } from './i18n';

const locales: Record<Lang, string> = { bg: 'bg-BG', en: 'en-GB' };

export function km(metres: number, lang: Lang): string {
  return `${(metres / 1000).toLocaleString(locales[lang], { minimumFractionDigits: 2, maximumFractionDigits: 2 })} km`;
}

export function metres(value: number, lang: Lang): string {
  return `${Math.round(value).toLocaleString(locales[lang])} m`;
}

export function percent(share: number, lang: Lang): string {
  return `${Math.round(share * 100).toLocaleString(locales[lang])} %`;
}

export function grade(value: number, lang: Lang): string {
  return `${value.toLocaleString(locales[lang], { minimumFractionDigits: 1, maximumFractionDigits: 1 })} %`;
}

/** Riding time at an easy city pace (15 km/h), rounded to 5 minutes; only a rough guide. */
export function duration(metres: number, lang: Lang): string {
  const minutes = Math.max(5, Math.round(((metres / 1000 / 15) * 60) / 5) * 5);
  const hours = Math.floor(minutes / 60);
  const rest = minutes % 60;
  const h = lang === 'bg' ? 'ч' : 'h';
  const min = 'min';
  return hours > 0 ? `${hours} ${h} ${rest} ${min}` : `${rest} ${min}`;
}
