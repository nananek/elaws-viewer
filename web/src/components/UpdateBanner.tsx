import { performUpdateReload, useUpdate } from '../state/update.js';
import { Icon } from './Icon.js';

/**
 * Shown when the X-App-Version observed from the server doesn't match the
 * one baked into this bundle. Clicking the button reloads so the new code is
 * in effect immediately.
 */
export function UpdateBanner() {
  const updateAvailable = useUpdate((s) => s.updateAvailable);
  const clientVersion = useUpdate((s) => s.clientVersion);
  const serverVersion = useUpdate((s) => s.serverVersion);

  if (!updateAvailable) return null;

  return (
    <div
      role="status"
      data-update-banner
      className="flex w-full shrink-0 flex-wrap items-center gap-2 border-b border-border bg-surface-muted px-4 py-2 text-sm text-ink"
    >
      <Icon name="download" size={16} className="text-accent" />
      <span>新しいバージョンが利用可能です</span>
      <span className="font-mono text-xs text-muted">
        {clientVersion} → {serverVersion}
      </span>
      <button
        type="button"
        onClick={() => { void performUpdateReload(); }}
        className="btn btn-primary btn-sm ml-auto"
      >
        リロード
      </button>
    </div>
  );
}
