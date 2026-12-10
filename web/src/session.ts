import type { Session } from './api/types';

const KEY = 'veloroute.session';

/** Sign out a minute before the token expires, so no request is sent with a dying token. */
const MARGIN_MS = 60_000;

/** The stored session, or null when there is none, it is unreadable or its token has expired. */
export function loadSession(storage: Storage = localStorage, now: number = Date.now()): Session | null {
  const text = storage.getItem(KEY);
  if (!text) return null;
  try {
    const session = JSON.parse(text) as Session;
    if (typeof session.token === 'string' && isValid(session, now)) return session;
  } catch {
    // fall through: a broken entry is removed
  }
  storage.removeItem(KEY);
  return null;
}

export function storeSession(session: Session | null, storage: Storage = localStorage): void {
  if (session) storage.setItem(KEY, JSON.stringify(session));
  else storage.removeItem(KEY);
}

export function isValid(session: Session, now: number = Date.now()): boolean {
  const expires = Date.parse(session.expiresAt);
  return Number.isFinite(expires) && expires - MARGIN_MS > now;
}
