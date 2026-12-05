import { useSyncExternalStore } from 'react';

const KEY = 'elaws.recentLaw';
const EVENT = 'elaws:recent';

export interface RecentLaw {
  lawId: string;
  title: string;
  at: number;
}

let cached: RecentLaw | null | undefined;

function parse(): RecentLaw | null {
  try {
    const raw = localStorage.getItem(KEY);
    if (!raw) return null;
    const value = JSON.parse(raw) as Partial<RecentLaw>;
    if (!value.lawId || !value.title) return null;
    return { lawId: value.lawId, title: value.title, at: value.at ?? 0 };
  } catch {
    return null;
  }
}

export function getRecentLaw(): RecentLaw | null {
  if (cached === undefined) cached = parse();
  return cached;
}

export function saveRecentLaw(lawId: string, title: string): void {
  const value: RecentLaw = { lawId, title, at: Date.now() };
  cached = value;
  try {
    localStorage.setItem(KEY, JSON.stringify(value));
  } catch {
    // localStorage may be unavailable (private mode); keep the in-memory value.
  }
  window.dispatchEvent(new Event(EVENT));
}

export function clearRecentLaw(): void {
  cached = null;
  try {
    localStorage.removeItem(KEY);
  } catch {
    // ignore
  }
  window.dispatchEvent(new Event(EVENT));
}

function subscribe(callback: () => void): () => void {
  window.addEventListener(EVENT, callback);
  window.addEventListener('storage', callback);
  return () => {
    window.removeEventListener(EVENT, callback);
    window.removeEventListener('storage', callback);
  };
}

export function useRecentLaw(): RecentLaw | null {
  return useSyncExternalStore(subscribe, getRecentLaw, () => null);
}
