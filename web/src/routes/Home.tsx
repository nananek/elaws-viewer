import { useState } from 'react';
import { useQuery } from '@tanstack/react-query';
import { fetchLaws } from '../api/laws.js';
import { fetchFolders } from '../api/folders.js';
import { FolderTree } from '../components/FolderTree.js';
import { AddLawModal } from '../components/AddLawModal.js';
import { Icon } from '../components/Icon.js';

export function HomePage() {
  const lawsQuery = useQuery({ queryKey: ['laws'], queryFn: fetchLaws });
  const foldersQuery = useQuery({ queryKey: ['folders'], queryFn: fetchFolders });
  const [addOpen, setAddOpen] = useState(false);

  return (
    <div className="mx-auto max-w-5xl px-4 py-8 sm:px-6">
      <div className="flex flex-wrap items-end justify-between gap-4">
        <div>
          <h1 className="text-2xl font-bold text-ink">法令一覧</h1>
          <p className="mt-1 text-base text-muted">
            ダウンロードした法令をフォルダで整理して開けます。
          </p>
        </div>
        <button
          type="button"
          onClick={() => setAddOpen(true)}
          className="btn btn-primary"
          data-testid="add-law-button"
        >
          <Icon name="plus" size={18} />
          法令を追加
        </button>
      </div>

      {(lawsQuery.isLoading || foldersQuery.isLoading) && (
        <p className="mt-8 text-base text-muted" role="status">読み込み中…</p>
      )}

      {lawsQuery.error && (
        <div className="mt-6 rounded-md border border-[#e3bdb8] bg-danger-soft px-4 py-3 text-sm text-danger" role="alert">
          法令一覧を取得できませんでした。サーバーの接続を確認してください。
        </div>
      )}

      {lawsQuery.data && foldersQuery.data && (
        <div className="mt-6">
          <div className="mb-3 flex flex-wrap gap-x-4 gap-y-1 text-sm text-muted">
            <span>{lawsQuery.data.count} 件の法令</span>
            <span>{foldersQuery.data.count} 個のフォルダ</span>
          </div>

          {lawsQuery.data.count === 0 ? (
            <div className="card grid place-items-center px-6 py-16 text-center">
              <span className="mb-4 grid h-12 w-12 place-items-center rounded-full bg-accent-soft text-accent">
                <Icon name="book" size={24} />
              </span>
              <h2 className="text-lg font-semibold text-ink">まだ法令がありません</h2>
              <p className="mt-1 max-w-md text-base text-muted">
                「法令を追加」から e-Gov を検索して、最初の法令をダウンロードしてください。
              </p>
              <button type="button" onClick={() => setAddOpen(true)} className="btn btn-primary mt-6">
                <Icon name="plus" size={18} />
                法令を追加
              </button>
            </div>
          ) : (
            <div className="card p-3 sm:p-4">
              <FolderTree folders={foldersQuery.data.folders} laws={lawsQuery.data.laws} />
            </div>
          )}
        </div>
      )}

      <AddLawModal open={addOpen} onClose={() => setAddOpen(false)} />
    </div>
  );
}
