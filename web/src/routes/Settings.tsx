import { useRef, useState } from 'react';
import { useAuth } from '../state/auth.js';
import { Icon } from '../components/Icon.js';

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

export function SettingsPage() {
  const username = useAuth((s) => s.username);
  const [selectedFile, setSelectedFile] = useState<File | null>(null);
  const [importing, setImporting] = useState(false);
  const [stats, setStats] = useState<MergeStats | null>(null);
  const [error, setError] = useState<string | null>(null);
  const fileInputRef = useRef<HTMLInputElement>(null);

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
