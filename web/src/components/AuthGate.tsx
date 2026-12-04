import { useEffect } from 'react';
import type { QueryClient } from '@tanstack/react-query';
import { App } from '../App.js';
import { LoginPage } from '../routes/Login.js';
import { useAuth } from '../state/auth.js';
import { startTabsSync } from '../state/tabs.js';
import { registerChangeFeedInvalidations } from '../api/changeFeedBridge.js';
import { disconnectChangeFeed } from '../api/events.js';
import { Icon } from './Icon.js';

export function AuthGate({ queryClient }: { queryClient: QueryClient }) {
  const status = useAuth((s) => s.status);

  useEffect(() => {
    void useAuth.getState().check();
  }, []);

  useEffect(() => {
    if (status !== 'authenticated') {
      disconnectChangeFeed();
      return;
    }
    startTabsSync();
    return registerChangeFeedInvalidations(queryClient);
  }, [status, queryClient]);

  if (status === 'checking') {
    return (
      <div className="grid min-h-screen place-items-center bg-bg px-6">
        <div className="flex items-center gap-3 text-muted" role="status">
          <span className="grid h-9 w-9 place-items-center rounded-md bg-accent text-white">
            <Icon name="book" size={20} />
          </span>
          <span className="text-base">読み込み中…</span>
        </div>
      </div>
    );
  }

  if (status === 'anonymous') return <LoginPage />;
  return <App />;
}
