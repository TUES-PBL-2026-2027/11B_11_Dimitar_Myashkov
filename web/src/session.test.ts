import { describe, expect, it } from 'vitest';
import type { Session } from './api/types';
import { isValid, loadSession, storeSession } from './session';

class MemoryStorage implements Storage {
  private items = new Map<string, string>();
  get length() { return this.items.size; }
  clear() { this.items.clear(); }
  getItem(key: string) { return this.items.get(key) ?? null; }
  key(index: number) { return [...this.items.keys()][index] ?? null; }
  removeItem(key: string) { this.items.delete(key); }
  setItem(key: string, value: string) { this.items.set(key, value); }
}

const NOW = Date.parse('2026-12-11T10:00:00Z');

function session(expiresAt: string): Session {
  return {
    token: 'abc',
    tokenType: 'Bearer',
    expiresAt,
    user: { id: 1, username: 'dimitar', email: 'd@example.com', role: 'USER' },
  };
}

describe('session', () => {
  it('is kept while the token is valid', () => {
    const storage = new MemoryStorage();
    storeSession(session('2026-12-12T10:00:00Z'), storage);
    expect(loadSession(storage, NOW)?.user.username).toBe('dimitar');
  });

  it('is dropped once the token has (almost) expired', () => {
    const storage = new MemoryStorage();
    storeSession(session('2026-12-11T10:00:30Z'), storage); // 30 s left: inside the safety margin
    expect(loadSession(storage, NOW)).toBeNull();
    expect(storage.length).toBe(0);
  });

  it('drops a broken entry instead of failing', () => {
    const storage = new MemoryStorage();
    storage.setItem('veloroute.session', '{not json');
    expect(loadSession(storage, NOW)).toBeNull();
    expect(storage.length).toBe(0);
  });

  it('signing out removes it', () => {
    const storage = new MemoryStorage();
    storeSession(session('2026-12-12T10:00:00Z'), storage);
    storeSession(null, storage);
    expect(loadSession(storage, NOW)).toBeNull();
  });

  it('an unreadable expiry is not valid', () => {
    expect(isValid(session('tomorrow'), NOW)).toBe(false);
  });
});
