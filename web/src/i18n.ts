import { createContext, useContext } from 'react';

// All interface text in one place. Bulgarian is the default; English is the second language.

export type Lang = 'bg' | 'en';

const bg = {
  tagline: 'Велосипедни маршрути в София без стълби',
  howTo: 'Кликнете на картата за начало, после за край. Маркерите могат да се местят.',
  from: 'Начало',
  to: 'Край',
  notSet: 'изберете на картата',
  swap: 'Размени',
  clear: 'Изчисти',
  bike: 'Велосипед',
  'profile.city': 'Градски',
  'profile.mountain': 'Планински',
  'profile.cargo': 'Товарен / с ремарке',
  pushing: 'Разреши кратко бутане (до 50 м по тротоар)',
  routing: 'Търся маршрут…',
  distance: 'Дължина',
  time: 'Време (≈15 км/ч)',
  ascent: 'Изкачване',
  descent: 'Спускане',
  maxGrade: 'Макс. наклон',
  bikeInfra: 'По велоалеи и паркове',
  unpaved: 'Без асфалт',
  pushed: 'Бутане',
  difficulty: 'Трудност',
  'difficulty.EASY': 'лесен',
  'difficulty.MEDIUM': 'среден',
  'difficulty.HARD': 'труден',
  elevation: 'Профил на релефа',
  elevationAxis: 'Надм. височина (м)',
  distanceAxis: 'Разстояние (км)',
  gpx: 'Изтегли GPX',
  noStairs: 'Без стълби',
  allowPushing: 'Разреши бутане',
  errorTitle: 'Няма маршрут',
  networkError: 'Сървърът не отговаря. Опитайте отново.',
  language: 'English',
} as const;

export type Key = keyof typeof bg;

const en: Record<Key, string> = {
  tagline: 'Bike routes in Sofia without stairs',
  howTo: 'Click the map for the start, then for the end. Drag the markers to adjust.',
  from: 'Start',
  to: 'End',
  notSet: 'pick on the map',
  swap: 'Swap',
  clear: 'Clear',
  bike: 'Bike',
  'profile.city': 'City',
  'profile.mountain': 'Mountain',
  'profile.cargo': 'Cargo / trailer',
  pushing: 'Allow short pushing (up to 50 m on footways)',
  routing: 'Finding a route…',
  distance: 'Distance',
  time: 'Time (≈15 km/h)',
  ascent: 'Climb',
  descent: 'Descent',
  maxGrade: 'Steepest',
  bikeInfra: 'On cycleways and parks',
  unpaved: 'Unpaved',
  pushed: 'Pushing',
  difficulty: 'Difficulty',
  'difficulty.EASY': 'easy',
  'difficulty.MEDIUM': 'medium',
  'difficulty.HARD': 'hard',
  elevation: 'Elevation profile',
  elevationAxis: 'Elevation (m)',
  distanceAxis: 'Distance (km)',
  gpx: 'Download GPX',
  noStairs: 'No stairs',
  allowPushing: 'Allow pushing',
  errorTitle: 'No route',
  networkError: 'The server does not answer. Please try again.',
  language: 'Български',
};

export const dictionaries: Record<Lang, Record<Key, string>> = { bg, en };

export function translate(lang: Lang, key: Key): string {
  return dictionaries[lang][key];
}

export const LangContext = createContext<Lang>('bg');

/** t('distance') in the current language. */
export function useT(): (key: Key) => string {
  const lang = useContext(LangContext);
  return (key) => translate(lang, key);
}
