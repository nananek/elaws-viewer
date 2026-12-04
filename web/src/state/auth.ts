import { create } from 'zustand';
import { useUpdate } from './update.js';

type AuthStatus = 'checking' | 'authenticated' | 'anonymous';

interface AuthState {
  status: AuthStatus;
  username: string | null;
  authDisabled: boolean;
  error: string | null;
  check: () => Promise<void>;
  login: (username: string, password: string) => Promise<void>;
  logout: () => Promise<void>;
  setAnonymous: () => void;
}

async function readError(res: Response): Promise<string> {
  try {
    const data = (await res.json()) as { error?: string; message?: string };
    return data.error ?? data.message ?? `${res.status} ${res.statusText}`;
  } catch {
    return `${res.status} ${res.statusText}`;
  }
}

export const useAuth = create<AuthState>((set, get) => ({
  status: 'checking',
  username: null,
  authDisabled: false,
  error: null,

  check: async () => {
    try {
      const res = await fetch('/api/auth/me', { credentials: 'same-origin' });
      // The auth check is often the first API request after a reload. Feed
      // its version header into the update banner just like the api client.
      const serverVersion = res.headers.get('x-app-version');
      if (serverVersion) useUpdate.getState().observeServerVersion(serverVersion);
      if (!res.ok) {
        set({ status: 'anonymous', username: null, error: null });
        return;
      }
      const data = (await res.json()) as { user?: { username?: string }; authDisabled?: boolean };
      set({
        status: 'authenticated',
        username: data.user?.username ?? null,
        authDisabled: Boolean(data.authDisabled),
        error: null,
      });
    } catch {
      set({ status: 'anonymous', username: null, error: null });
    }
  },

  login: async (username, password) => {
    set({ error: null });
    const res = await fetch('/api/auth/login', {
      method: 'POST',
      credentials: 'same-origin',
      headers: { 'content-type': 'application/json' },
      body: JSON.stringify({ username, password }),
    });
    if (!res.ok) {
      const message = await readError(res);
      set({ error: message });
      throw new Error(message);
    }
    const data = (await res.json()) as { user?: { username?: string } };
    set({ status: 'authenticated', username: data.user?.username ?? username, error: null });
  },

  logout: async () => {
    try {
      await fetch('/api/auth/logout', { method: 'POST', credentials: 'same-origin' });
    } finally {
      set({ status: 'anonymous', username: null, error: null });
    }
  },

  setAnonymous: () => {
    if (get().status !== 'anonymous') {
      set({ status: 'anonymous', username: null });
    }
  },
}));
