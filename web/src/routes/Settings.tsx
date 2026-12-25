import { useEffect, useRef, useState, type FormEvent } from 'react';
import { useAuth } from '../state/auth.js';
import { Icon } from '../components/Icon.js';
import {
  createApiToken,
  deleteApiToken,
  fetchApiTokens,
  type ApiToken,
} from '../api/tokens.js';

interface CountBucket {
  created?: number;
  updated: number;
  skipped?: number;
}

interface MergeStats {
  selections: CountBucket;
  bookmarks: CountBucket;
  tags: CountBucket;
  tagEntities: { updated: number };
  downloads: CountBucket;
  organizables: CountBucket;
  tabs: { updated: number };
  errors: string[];
}

const ROW_LABELS: Array<{ key: keyof MergeStats; label: string }> = [
  { key: 'selections', label: 'ハイライト' },
  { key: 'bookmarks', label: 'ブックマーク' },
  { key: 'tags', label: 'タグ適用' },
  { key: 'tagEntities', label: 'タグ定義' },
  { key: 'downloads', label: '法令' },
  { key: 'organizables', label: 'フォルダ' },
  { key: 'tabs', label: '開いているタブ' },
];

function formatBytes(n: number): string {
  if (n < 1024) return `${n} B`;
  if (n < 1024 * 1024) return `${(n / 1024).toFixed(1)} KB`;
  return `${(n / 1024 / 1024).toFixed(1)} MB`;
}

function formatRow(bucket: CountBucket | { updated: number }): string {
  if (!('created' in bucket)) return `更新 ${bucket.updated}`;
  return `新規 ${bucket.created ?? 0} / 更新 ${bucket.updated} / スキップ ${bucket.skipped ?? 0}`;
}

function formatDateTime(iso: string | null): string {
  if (!iso) return '—';
  const d = new Date(iso);
  if (Number.isNaN(d.getTime())) return iso;
  return d.toLocaleString('ja-JP', { dateStyle: 'medium', timeStyle: 'short' });
}

export function SettingsPage() {
  const username = useAuth((s) => s.username);
  const [selectedFile, setSelectedFile] = useState<File | null>(null);
  const [importing, setImporting] = useState(false);
  const [stats, setStats] = useState<MergeStats | null>(null);
  const [error, setError] = useState<string | null>(null);
  const fileInputRef = useRef<HTMLInputElement>(null);

  const [tokens, setTokens] = useState<ApiToken[]>([]);
  const [loadingTokens, setLoadingTokens] = useState(true);
  const [tokenError, setTokenError] = useState<string | null>(null);
  const [tokenName, setTokenName] = useState('');
  const [tokenExpiryDays, setTokenExpiryDays] = useState('');
  const [creatingToken, setCreatingToken] = useState(false);
  const [newToken, setNewToken] = useState<string | null>(null);
  const [copied, setCopied] = useState(false);

  const mcpUrl =
    typeof window !== 'undefined' ? `${window.location.origin}/mcp` : '/mcp';

  async function loadTokens() {
    try {
      const data = await fetchApiTokens();
      setTokens(data.tokens);
      setTokenError(null);
    } catch (e) {
      setTokenError(e instanceof Error ? e.message : String(e));
    } finally {
      setLoadingTokens(false);
    }
  }

  useEffect(() => {
    void loadTokens();
  }, []);

  async function handleCreateToken(e: FormEvent<HTMLFormElement>) {
    e.preventDefault();
    const name = tokenName.trim();
    if (!name || creatingToken) return;
    setTokenError(null);
    setNewToken(null);
    setCopied(false);
    let expiresInDays: number | undefined;
    if (tokenExpiryDays.trim() !== '') {
      const days = Number(tokenExpiryDays);
      if (!Number.isFinite(days) || days < 1 || days > 3650) {
        setTokenError('有効期限は 1〜3650 日の整数で指定してください');
        return;
      }
      expiresInDays = Math.floor(days);
    }
    setCreatingToken(true);
    try {
      const res = await createApiToken({ name, expiresInDays });
      setNewToken(res.token);
      setTokenName('');
      setTokenExpiryDays('');
      await loadTokens();
    } catch (e) {
      setTokenError(e instanceof Error ? e.message : String(e));
    } finally {
      setCreatingToken(false);
    }
  }

  async function handleDeleteToken(token: ApiToken) {
    if (
      !window.confirm(
        `トークン「${token.name}」を削除しますか？このトークンを使っているクライアントは接続できなくなります。`,
      )
    ) {
      return;
    }
    setTokenError(null);
    try {
      await deleteApiToken(token.id);
      await loadTokens();
    } catch (e) {
      setTokenError(e instanceof Error ? e.message : String(e));
    }
  }

  async function copyNewToken() {
    if (!newToken) return;
    try {
      await navigator.clipboard.writeText(newToken);
      setCopied(true);
      window.setTimeout(() => setCopied(false), 2000);
    } catch {
      setTokenError('クリップボードにコピーできませんでした');
    }
  }

  async function logout() {
    await useAuth.getState().logout();
    window.location.reload();
  }

  async function runImport() {
    if (!selectedFile) return;
    setImporting(true);
    setStats(null);
    setError(null);
    try {
      const text = await selectedFile.text();
      const bundle = JSON.parse(text) as unknown;
      const res = await fetch('/api/import', {
        method: 'POST',
        credentials: 'same-origin',
        headers: { 'content-type': 'application/json' },
        body: JSON.stringify(bundle),
      });
      const data = (await res.json()) as { stats?: MergeStats; error?: string };
      if (!res.ok) throw new Error(data.error ?? `${res.status} ${res.statusText}`);
      setStats(data.stats as MergeStats);
    } catch (e) {
      setError(e instanceof Error ? e.message : String(e));
    } finally {
      setImporting(false);
    }
  }

  return (
    <div className="mx-auto max-w-3xl space-y-8 px-4 py-8 sm:px-6">
      <div>
        <h1 className="text-2xl font-bold text-ink">設定</h1>
        <p className="mt-1 text-base text-muted">アカウント、バックアップ、データの移行を管理します。</p>
      </div>

      <section className="card p-5">
        <h2 className="text-lg font-semibold text-ink">アカウント</h2>
        <div className="mt-3 flex flex-wrap items-center justify-between gap-3">
          <div>
            <p className="text-sm text-muted">ログイン中のユーザー</p>
            <p className="text-base font-semibold text-ink">{username ?? '—'}</p>
          </div>
          <button type="button" onClick={logout} className="btn btn-secondary">
            <Icon name="logout" size={18} />
            ログアウト
          </button>
        </div>
      </section>

      <section className="card p-5" data-testid="api-tokens-section">
        <h2 className="text-lg font-semibold text-ink">API トークン / MCP</h2>
        <p className="mt-1 text-base text-muted">
          MCP クライアントなどから Bearer 認証で接続するためのトークンを管理します。
          トークンは作成時に一度だけ表示されます。
        </p>
        <dl className="mt-3 grid grid-cols-1 gap-x-4 gap-y-1 text-sm sm:grid-cols-[10rem_1fr]">
          <dt className="text-muted">MCP エンドポイント</dt>
          <dd className="break-all text-ink">
            <code className="font-mono">{mcpUrl}</code>
          </dd>
          <dt className="text-muted">認証ヘッダ</dt>
          <dd className="text-ink">
            <code className="font-mono">Authorization: Bearer &lt;token&gt;</code>
          </dd>
        </dl>

        <form onSubmit={handleCreateToken} className="mt-5 space-y-3" noValidate>
          <div className="grid gap-3 sm:grid-cols-[1fr_11rem]">
            <div>
              <label htmlFor="api-token-name" className="mb-1 block text-sm font-medium text-ink">
                トークン名
              </label>
              <input
                id="api-token-name"
                type="text"
                className="input"
                placeholder="例: Claude Desktop"
                maxLength={100}
                value={tokenName}
                onChange={(e) => setTokenName(e.target.value)}
              />
            </div>
            <div>
              <label htmlFor="api-token-expiry" className="mb-1 block text-sm font-medium text-ink">
                有効期限（日）
              </label>
              <input
                id="api-token-expiry"
                type="number"
                min={1}
                max={3650}
                className="input"
                placeholder="無期限"
                value={tokenExpiryDays}
                onChange={(e) => setTokenExpiryDays(e.target.value)}
              />
            </div>
          </div>
          <button
            type="submit"
            className="btn btn-primary"
            disabled={!tokenName.trim() || creatingToken}
          >
            {creatingToken ? '作成中…' : 'トークンを作成'}
          </button>
        </form>

        {newToken && (
          <div
            className="mt-4 rounded-md border border-[#b9cdc4] bg-accent-soft p-3"
            role="status"
            data-testid="new-api-token"
          >
            <p className="text-sm font-semibold text-ink">
              このトークンは一度だけ表示されます。安全な場所に保管してください。
            </p>
            <code className="mt-2 block break-all rounded bg-surface px-2 py-1.5 font-mono text-sm text-ink">
              {newToken}
            </code>
            <button
              type="button"
              onClick={() => void copyNewToken()}
              className="btn btn-secondary btn-sm mt-2"
            >
              {copied ? 'コピーしました' : 'コピー'}
            </button>
          </div>
        )}

        {tokenError && (
          <div
            className="mt-3 rounded-md border border-[#e3bdb8] bg-danger-soft px-3 py-2 text-sm text-danger"
            role="alert"
          >
            {tokenError}
          </div>
        )}

        <div className="mt-5">
          <h3 className="text-base font-semibold text-ink">登録済みのトークン</h3>
          {loadingTokens ? (
            <p className="mt-2 text-sm text-muted">読み込み中…</p>
          ) : tokens.length === 0 ? (
            <p className="mt-2 text-sm text-muted">まだトークンはありません。</p>
          ) : (
            <ul className="mt-2 space-y-2" data-testid="api-token-list">
              {tokens.map((token) => (
                <li
                  key={token.id}
                  className="flex flex-wrap items-start justify-between gap-3 rounded-md border border-border px-3 py-2"
                  data-testid={`api-token-${token.id}`}
                >
                  <div className="min-w-0">
                    <p className="font-semibold text-ink">{token.name}</p>
                    <p className="mt-0.5 text-sm text-muted">
                      <code className="font-mono">{token.prefix}…</code>
                      <span> ・ 作成 {formatDateTime(token.createdAt)}</span>
                      <span> ・ 最終使用 {formatDateTime(token.lastUsedAt)}</span>
                      <span> ・ 有効期限 {token.expiresAt ? formatDateTime(token.expiresAt) : '無期限'}</span>
                    </p>
                  </div>
                  <button
                    type="button"
                    onClick={() => void handleDeleteToken(token)}
                    className="btn btn-danger btn-sm"
                    aria-label={`トークン ${token.name} を削除`}
                  >
                    <Icon name="trash" size={16} />
                    削除
                  </button>
                </li>
              ))}
            </ul>
          )}
        </div>
      </section>

      <section className="card p-5">
        <h2 className="text-lg font-semibold text-ink">エクスポート</h2>
        <p className="mt-1 text-base text-muted">
          ハイライト・ブックマーク・タグ・フォルダ・法令一覧を JSON で保存します。
        </p>
        <a href="/api/export" className="btn btn-primary mt-4" download>
          <Icon name="download" size={18} />
          annotations.json をダウンロード
        </a>
      </section>

      <section className="card p-5">
        <h2 className="text-lg font-semibold text-ink">インポート</h2>
        <p className="mt-1 text-base text-muted">
          JSON を読み込み、既存データとマージします。
        </p>

        <details className="mt-3 text-sm text-muted">
          <summary className="cursor-pointer font-medium text-ink">マージ規則</summary>
          <p className="mt-2">
            同じ ID の行は <code className="font-mono">updatedAt</code> が新しい方を優先します。
            既存データは削除されません。
          </p>
        </details>

        <input
          ref={fileInputRef}
          type="file"
          accept="application/json,.json"
          className="sr-only"
          onChange={(e) => {
            const f = e.target.files?.[0] ?? null;
            setSelectedFile(f);
            setStats(null);
            setError(null);
          }}
        />
        <div className="mt-4 flex flex-wrap items-center gap-3">
          <button
            type="button"
            onClick={() => fileInputRef.current?.click()}
            disabled={importing}
            className="btn btn-secondary"
          >
            <Icon name="upload" size={18} />
            ファイルを選ぶ
          </button>
          <button
            type="button"
            onClick={runImport}
            disabled={!selectedFile || importing}
            className="btn btn-primary"
          >
            {importing ? 'マージ中…' : 'インポート実行'}
          </button>
          {selectedFile && (
            <span className="text-sm text-muted" data-testid="selected-file">
              {selectedFile.name} ({formatBytes(selectedFile.size)})
            </span>
          )}
        </div>

        {importing && (
          <p className="mt-3 text-sm text-muted" role="status">マージ中… 大きいデータでは数秒かかります。</p>
        )}

        {error && (
          <div className="mt-3 rounded-md border border-[#e3bdb8] bg-danger-soft px-3 py-2 text-sm text-danger" role="alert">
            {error}
          </div>
        )}

        {stats && (
          <div className="mt-4" data-testid="merge-result">
            <h3 className="text-base font-semibold text-ink">マージ結果</h3>
            <dl className="mt-2 grid grid-cols-1 gap-x-6 gap-y-1 text-sm sm:grid-cols-[10rem_1fr]">
              {ROW_LABELS.map((row) => (
                <div key={row.key} className="contents">
                  <dt className="text-muted">{row.label}</dt>
                  <dd className="text-ink">{formatRow(stats[row.key] as CountBucket)}</dd>
                </div>
              ))}
            </dl>
            {stats.errors.length > 0 && (
              <div className="mt-3 rounded-md border border-[#e3bdb8] bg-danger-soft px-3 py-2 text-sm text-danger" role="alert">
                <p className="font-semibold">エラー {stats.errors.length} 件</p>
                <ul className="mt-1 list-disc pl-5">
                  {stats.errors.map((msg, i) => <li key={i}>{msg}</li>)}
                </ul>
              </div>
            )}
          </div>
        )}
      </section>

      <section className="card p-5">
        <h2 className="text-lg font-semibold text-ink">バックアップ</h2>
        <p className="mt-1 text-base text-muted">
          サーバーは毎日 03:00 JST に SQLite のスナップショットを保存し、直近 14 日分を保持します。
        </p>
        <button
          type="button"
          onClick={async () => {
            const res = await fetch('/api/backup', { method: 'POST', credentials: 'same-origin' });
            if (!res.ok) setError('バックアップに失敗しました');
          }}
          className="btn btn-secondary mt-4"
        >
          今すぐバックアップ
        </button>
      </section>
    </div>
  );
}
