import { useEffect, useMemo, useState } from 'react';
import { Link } from '@tanstack/react-router';
import { useMutation, useQueryClient } from '@tanstack/react-query';
import type { DownloadedLaw } from '@elaws/shared/types';
import { computeRevisionStatus, REVISION_STATUS_LABEL, type RevisionStatus } from '@elaws/shared/revision';
import type { RoppoGroup, RoppoItem, RoppoSet } from '../api/roppoSets.js';
import {
  type Folder,
  createFolderApi,
  deleteFolderApi,
  renameFolderApi,
  setLawFolderApi,
} from '../api/folders.js';
import { deleteLaw, downloadLaw } from '../api/laws.js';
import { createRoppoSet, replaceRoppoSet } from '../api/roppoSets.js';
import { RoppoSetEditor } from './RoppoSetEditor.js';
import { clearRecentLaw, useRecentLaw } from '../state/recent.js';
import { MY_SELECT_ID, MY_SELECT_NAME, findDownloadedLaw, findLatestDownloadedLaw, normalizeRoppoSet, resolveLawId, useLawOpener, useRoppoLibrary } from '../state/roppo.js';
import { AddLawModal } from './AddLawModal.js';
import { LawRevisionsModal } from './LawRevisionsModal.js';
import { Icon } from './Icon.js';

type Browse =
  | { kind: 'library'; folderUuid: string | null }
  | { kind: 'set'; setId: string; groupUuid: string | null };

interface SetVersionTarget {
  set: RoppoSet;
  item: RoppoItem;
  baseLawId: string;
  lawNum: string;
}

interface SetVersionPatch {
  lawId: string | null;
  autoLatest: boolean;
}

const ROOT_PATH = '/';

function childFolders(folders: Folder[], parentUuid: string | null): Folder[] {
  return folders
    .filter((f) => (f.parentUuid ?? null) === parentUuid)
    .sort((a, b) => a.order - b.order || a.title.localeCompare(b.title, 'ja'));
}

function lawsInPath(laws: DownloadedLaw[], path: string): DownloadedLaw[] {
  return laws
    .filter((l) => (l.filepath || ROOT_PATH) === path)
    .sort((a, b) => a.lawTitle.localeCompare(b.lawTitle, 'ja'));
}

function folderPath(folders: Folder[], uuid: string | null): Folder | null {
  if (!uuid) return null;
  return folders.find((f) => f.uuid === uuid) ?? null;
}

function ancestors(folders: Folder[], folder: Folder | null): Folder[] {
  const out: Folder[] = [];
  let cur = folder;
  while (cur) {
    out.unshift(cur);
    cur = cur.parentUuid ? folderPath(folders, cur.parentUuid) : null;
  }
  return out;
}

function setItemStatus(law: DownloadedLaw | undefined): string {
  return law ? '取得済み' : '未取得';
}

function revisionStatus(law: DownloadedLaw | undefined, laws: DownloadedLaw[]): RevisionStatus | null {
  if (!law) return null;
  const siblings = laws.filter((l) => l.lawNum === law.lawNum).map((l) => l.filename);
  return computeRevisionStatus(law.filename, siblings);
}

type BadgeStatus = RevisionStatus | 'auto';

function RevisionBadge({ status }: { status: BadgeStatus | null }) {
  if (!status) return null;
  const cls =
    status === 'current' || status === 'auto'
      ? 'badge-accent'
      : status === 'past'
        ? 'badge-muted'
        : 'badge-warning';
  const label = status === 'auto' ? '自動最新' : REVISION_STATUS_LABEL[status];
  return (
    <span className={`badge ${cls}`} data-revision-status={status}>
      {label}
    </span>
  );
}

export function FileBrowser() {
  const lib = useRoppoLibrary();
  const opener = useLawOpener();
  const queryClient = useQueryClient();
  const [browse, setBrowse] = useState<Browse>({ kind: 'library', folderUuid: null });
  const [query, setQuery] = useState('');
  const [viewMode, setViewMode] = useState<'list' | 'grid'>('list');
  const [addOpen, setAddOpen] = useState(false);
  const [expandedSets, setExpandedSets] = useState<Set<string>>(new Set());
  const [newFolderOpen, setNewFolderOpen] = useState(false);
  const [newFolderName, setNewFolderName] = useState('');
  const [renamingUuid, setRenamingUuid] = useState<string | null>(null);
  const [renameValue, setRenameValue] = useState('');
  const [dropPath, setDropPath] = useState<string | null>(null);
  const [preparing, setPreparing] = useState<{ done: number; total: number } | null>(null);
  const [editingSet, setEditingSet] = useState<RoppoSet | null>(null);
  const [versionTarget, setVersionTarget] = useState<SetVersionTarget | null>(null);
  const [sidebarOpen, setSidebarOpen] = useState(false);
  const recent = useRecentLaw();
  const browseSetId = browse.kind === 'library' ? MY_SELECT_ID : browse.setId;

  // Restore the set chosen last time and follow the tab sheet's set switcher.
  useEffect(() => {
    if (lib.isLoading || !lib.selectedId || lib.selectedId === browseSetId) return;
    const selected = lib.sets.find((set) => set.uuid === lib.selectedId);
    if (!selected) return;
    if (selected.uuid === MY_SELECT_ID) {
      setBrowse({ kind: 'library', folderUuid: null });
    } else {
      setBrowse({ kind: 'set', setId: selected.uuid, groupUuid: null });
    }
  }, [browseSetId, lib.isLoading, lib.selectedId, lib.sets]);

  const createFolderMut = useMutation({
    mutationFn: (input: { title: string; parentUuid: string | null }) => createFolderApi(input),
    onSuccess: () => void queryClient.invalidateQueries({ queryKey: ['folders'] }),
  });
  const renameFolderMut = useMutation({
    mutationFn: ({ uuid, title }: { uuid: string; title: string }) => renameFolderApi(uuid, title),
    onSuccess: () => void queryClient.invalidateQueries({ queryKey: ['folders'] }),
  });
  const deleteFolderMut = useMutation({
    mutationFn: deleteFolderApi,
    onSuccess: () => void queryClient.invalidateQueries({ queryKey: ['folders'] }),
  });
  const moveLawMut = useMutation({
    mutationFn: ({ filename, path }: { filename: string; path: string }) => setLawFolderApi(filename, path),
    onSuccess: () => void queryClient.invalidateQueries({ queryKey: ['laws'] }),
  });
  const deleteLawMut = useMutation({
    mutationFn: deleteLaw,
    onSuccess: () => void queryClient.invalidateQueries({ queryKey: ['laws'] }),
  });

  const selectedSet = browse.kind === 'set'
    ? lib.sets.find((s) => s.uuid === browse.setId) ?? null
    : null;
  const selectedGroup = selectedSet && browse.kind === 'set'
    ? selectedSet.groups.find((g) => g.uuid === browse.groupUuid) ?? null
    : null;
  const currentFolder = browse.kind === 'library' ? folderPath(lib.folders, browse.folderUuid) : null;
  const currentPath = currentFolder?.path ?? ROOT_PATH;
  const foldersHere = browse.kind === 'library' ? childFolders(lib.folders, browse.folderUuid) : [];
  const lawsHere = browse.kind === 'library' ? lawsInPath(lib.laws, currentPath) : [];
  const filteredLaws = useMemo(() => {
    const needle = query.trim().toLowerCase();
    if (!needle) return lawsHere;
    return lawsHere.filter((l) => (l.lawTitle + ' ' + l.lawNum).toLowerCase().includes(needle));
  }, [lawsHere, query]);
  const filteredFolders = useMemo(() => {
    const needle = query.trim().toLowerCase();
    if (!needle) return foldersHere;
    return foldersHere.filter((f) => f.title.toLowerCase().includes(needle));
  }, [foldersHere, query]);

  function openSet(set: RoppoSet) {
    lib.selectSet(set.uuid);
    setExpandedSets((prev) => new Set(prev).add(set.uuid));
    if (set.uuid === MY_SELECT_ID) {
      setBrowse({ kind: 'library', folderUuid: null });
    } else {
      setBrowse({ kind: 'set', setId: set.uuid, groupUuid: null });
    }
    setQuery('');
    setSidebarOpen(false);
  }

  function openGroup(set: RoppoSet, group: RoppoGroup | null) {
    lib.selectSet(set.uuid);
    if (set.uuid === MY_SELECT_ID) {
      setBrowse({ kind: 'library', folderUuid: group?.uuid ?? null });
    } else {
      setBrowse({ kind: 'set', setId: set.uuid, groupUuid: group?.uuid ?? null });
    }
    setQuery('');
    setSidebarOpen(false);
  }

  function openLibrary(folderUuid: string | null) {
    lib.selectSet(MY_SELECT_ID);
    setBrowse({ kind: 'library', folderUuid });
    setQuery('');
    setSidebarOpen(false);
  }

  async function openVersionPicker(set: RoppoSet, item: RoppoItem) {
    try {
      const known = item.lawId ?? findLatestDownloadedLaw(lib.laws, item.lawTitle)?.filename;
      const baseLawId = known?.split('_')[0] ?? await resolveLawId(item.lawTitle, item.lawId);
      const lawNum = lib.laws.find((law) => law.filename === known)?.lawNum ?? '';
      setVersionTarget({ set, item, baseLawId, lawNum });
    } catch (e) {
      alert(String(e));
    }
  }

  async function saveSetItemVersion(target: SetVersionTarget, patch: SetVersionPatch) {
    if (target.set.readOnly || target.set.uuid === MY_SELECT_ID) return;
    const groups = target.set.groups.map((group) => ({
      title: group.title,
      items: group.items.map((item) => ({
        lawTitle: item.lawTitle,
        lawId: item.uuid === target.item.uuid ? patch.lawId : item.lawId ?? null,
        autoLatest: item.uuid === target.item.uuid
          ? patch.autoLatest
          : item.autoLatest === true,
      })),
    }));
    await replaceRoppoSet(target.set.uuid, { name: target.set.name, groups });
    await queryClient.invalidateQueries({ queryKey: ['roppoSets'] });
  }

  async function applyAutoLatest(target: SetVersionTarget) {
    await saveSetItemVersion(target, { lawId: null, autoLatest: true });
    await opener.openInSet(target.item.lawTitle, null, true);
  }

  async function applyRevision(target: SetVersionTarget, revisionId: string) {
    await saveSetItemVersion(target, { lawId: revisionId, autoLatest: false });
  }

  async function prepareSet(set: RoppoSet) {
    const missing = set.groups.flatMap((g) => g.items).filter((item) => !findDownloadedLaw(lib.laws, item.lawTitle));
    if (missing.length === 0) return;
    if (!window.confirm(`未取得の${missing.length}法令をe-Govから取得しますか?`)) return;
    setPreparing({ done: 0, total: missing.length });
    let done = 0;
    for (const item of missing) {
      try {
        const lawId = await resolveLawId(item.lawTitle, item.lawId);
        await downloadLaw(lawId);
      } catch (e) {
        console.warn('[roppo] download failed:', item.lawTitle, e);
      }
      done += 1;
      setPreparing({ done, total: missing.length });
    }
    await queryClient.invalidateQueries({ queryKey: ['laws'] });
    setPreparing(null);
  }

  function onDropLaw(targetPath: string, e: React.DragEvent) {
    e.preventDefault();
    e.stopPropagation();
    const filename = e.dataTransfer.getData('application/x-law-filename');
    setDropPath(null);
    if (filename) moveLawMut.mutate({ filename, path: targetPath });
  }

  function addFolder(e: React.FormEvent) {
    e.preventDefault();
    const title = newFolderName.trim();
    if (!title) return;
    createFolderMut.mutate({ title, parentUuid: currentFolder?.uuid ?? null });
    setNewFolderName('');
    setNewFolderOpen(false);
  }

  const totalLaws = lib.laws.length;
  const totalFolders = lib.folders.length;

  return (
    <div className="relative flex h-full min-h-0 bg-bg" data-testid="file-browser">
      {sidebarOpen && (
        <button
          type="button"
          aria-label="セットとフォルダを閉じる"
          onClick={() => setSidebarOpen(false)}
          className="absolute inset-0 z-20 bg-black/20 md:hidden"
          data-testid="file-browser-sidebar-backdrop"
        />
      )}
      <aside
        className={`absolute inset-y-0 left-0 z-30 flex w-72 shrink-0 flex-col overflow-y-auto border-r border-border bg-surface p-3 transition-transform md:static md:z-auto md:w-64 md:translate-x-0 ${
          sidebarOpen ? 'translate-x-0' : '-translate-x-full'
        }`}
        data-testid="file-browser-sidebar"
        data-open={sidebarOpen ? '1' : '0'}
      >
        <div className="flex items-center justify-between px-2 pb-2">
          <span className="text-xs font-semibold uppercase tracking-wide text-muted">六法セット</span>
          <button
            type="button"
            onClick={() => {
              const name = window.prompt('新しいセット名');
              if (!name?.trim()) return;
              void createRoppoSet(name.trim()).then(({ set }) => {
                lib.selectSet(set.uuid);
                setEditingSet(normalizeRoppoSet(set));
                void queryClient.invalidateQueries({ queryKey: ['roppoSets'] });
              }).catch((e) => alert(String(e)));
            }}
            className="icon-btn h-7 w-7"
            aria-label="新しい六法セット"
            title="新しい六法セット"
          >
            <Icon name="plus" size={14} />
          </button>
        </div>
        <div className="space-y-0.5">
          {lib.sets.map((set) => {
            const active = browse.kind === 'library'
              ? set.uuid === MY_SELECT_ID
              : browse.kind === 'set' && browse.setId === set.uuid;
            const expanded = expandedSets.has(set.uuid) || active;
            return (
              <div key={set.uuid}>
                <button
                  type="button"
                  onClick={() => {
                    if (active && set.uuid !== MY_SELECT_ID) {
                      setExpandedSets((p) => {
                        const n = new Set(p);
                        if (n.has(set.uuid)) n.delete(set.uuid); else n.add(set.uuid);
                        return n;
                      });
                    } else {
                      openSet(set);
                    }
                  }}
                  className={`flex w-full items-center gap-2 rounded-md px-2 py-2 text-left text-sm ${
                    active ? 'bg-accent-soft font-semibold text-accent-strong' : 'text-ink hover:bg-surface-muted'
                  }`}
                  data-testid={`roppo-set-${set.slug || set.uuid}`}
                >
                  <Icon name="layers" size={16} className="shrink-0 text-accent" />
                  <span className="min-w-0 flex-1 truncate">{set.name}</span>
                  {set.readOnly && <span className="badge badge-muted">固定</span>}
                </button>
                {expanded && (
                  <div className="ml-4 border-l border-border pl-1">
                    {set.groups.map((group) => (
                      <button
                        key={group.uuid}
                        type="button"
                        onClick={() => openGroup(set, group)}
                        className={`flex w-full items-center gap-1.5 rounded-md px-2 py-1.5 text-left text-sm ${
                          active && browse.kind === 'set' && browse.groupUuid === group.uuid
                            ? 'bg-accent-soft text-accent-strong'
                            : 'text-muted hover:bg-surface-muted hover:text-ink'
                        }`}
                      >
                        <Icon name="folder" size={14} />
                        <span className="truncate">{group.title}</span>
                      </button>
                    ))}
                  </div>
                )}
              </div>
            );
          })}
        </div>

      </aside>

      <main className="flex min-w-0 flex-1 flex-col overflow-hidden" data-testid="file-browser-content">
        <div className="flex shrink-0 flex-wrap items-center gap-2 border-b border-border px-4 py-3">
          <button
            type="button"
            onClick={() => setSidebarOpen(true)}
            className="icon-btn h-11 w-11 shrink-0 md:hidden"
            aria-label="セットとフォルダ"
            data-testid="file-browser-sidebar-toggle"
          >
            <Icon name="menu" size={18} />
          </button>
          <div className="min-w-0 flex-1">
            <Breadcrumb
              browse={browse}
              set={selectedSet}
              group={selectedGroup}
              folder={currentFolder}
              folders={lib.folders}
              onOpenSet={() => selectedSet && openGroup(selectedSet, null)}
              onOpenGroup={() => selectedSet && selectedGroup && openGroup(selectedSet, selectedGroup)}
              onOpenFolder={openLibrary}
            />
            <div className="mt-0.5 text-sm text-muted">
              {browse.kind === 'set' && selectedSet
                ? `${selectedSet.groups.reduce((n, g) => n + g.items.length, 0)} 法令${selectedSet.readOnly ? ' · 公式セット（読み取り専用）' : ''}`
                : `${totalLaws} 件の法令 · ${totalFolders} 個のフォルダ`}
            </div>
          </div>
          <div className="flex items-center gap-1.5">
            {browse.kind === 'library' ? (
              <>
                <button type="button" className="btn btn-ghost btn-sm" onClick={() => setNewFolderOpen(true)}>
                  <Icon name="folder-plus" size={16} />
                  新規フォルダ
                </button>
                <button type="button" className="btn btn-ghost btn-sm" onClick={() => setAddOpen(true)} data-testid="add-law-button">
                  <Icon name="plus" size={16} />
                  法令を追加
                </button>
              </>
            ) : selectedSet && selectedSet.readOnly ? (
              <button type="button" className="btn btn-ghost btn-sm" onClick={() => void prepareSet(selectedSet)} disabled={!!preparing}>
                <Icon name="download" size={16} />
                {preparing ? `取得中 ${preparing.done}/${preparing.total}` : '未取得を取得'}
              </button>
            ) : selectedSet ? (
              <>
                <button type="button" className="btn btn-ghost btn-sm" onClick={() => void prepareSet(selectedSet)} disabled={!!preparing}>
                  <Icon name="download" size={16} />
                  {preparing ? `取得中 ${preparing.done}/${preparing.total}` : '未取得を取得'}
                </button>
                <button type="button" className="btn btn-ghost btn-sm" onClick={() => setEditingSet(selectedSet)}>
                  <Icon name="edit" size={16} />
                  編集
                </button>
              </>
            ) : null}
            <div className="hidden items-center rounded-md border border-border p-0.5 sm:flex">
              <button type="button" onClick={() => setViewMode('list')} className={`rounded px-2 py-1.5 ${viewMode === 'list' ? 'bg-accent-soft text-accent-strong' : 'text-muted'}`} aria-label="リスト表示">
                <Icon name="list" size={16} />
              </button>
              <button type="button" onClick={() => setViewMode('grid')} className={`rounded px-2 py-1.5 ${viewMode === 'grid' ? 'bg-accent-soft text-accent-strong' : 'text-muted'}`} aria-label="グリッド表示">
                <Icon name="grid" size={16} />
              </button>
            </div>
          </div>
        </div>

        <div className="flex shrink-0 items-center gap-2 border-b border-border px-4 py-2">
          <Icon name="search" size={16} className="text-muted" />
          <input
            type="search"
            value={query}
            onChange={(e) => setQuery(e.target.value)}
            placeholder={browse.kind === 'set' ? 'このセット内の法令名を検索' : 'このフォルダ内を検索'}
            className="input h-9 flex-1 border-0 bg-transparent px-0 focus:ring-0"
            aria-label="現在の一覧を検索"
          />
        </div>

        <div className="min-h-0 flex-1 overflow-y-auto p-4">
          {browse.kind === 'library' && recent && (
            <div className="mb-3 flex items-center gap-3 rounded-md border border-border bg-surface px-3 py-2">
              <Icon name="history" size={18} className="shrink-0 text-accent" />
              <div className="min-w-0 flex-1">
                <div className="text-xs text-muted">前回の続き</div>
                <Link
                  to="/law/$lawId"
                  params={{ lawId: recent.lawId }}
                  search={{ auto: undefined }}
                  className="block truncate font-semibold text-ink hover:underline"
                >
                  {recent.title}
                </Link>
              </div>
              <button
                type="button"
                onClick={clearRecentLaw}
                className="icon-btn h-9 w-9"
                aria-label="前回の続きを消去"
              >
                <Icon name="close" size={15} />
              </button>
            </div>
          )}
          {newFolderOpen && (
            <form onSubmit={addFolder} className="mb-3 flex max-w-md items-center gap-2">
              <input autoFocus value={newFolderName} onChange={(e) => setNewFolderName(e.target.value)} placeholder="フォルダ名" className="input h-10 flex-1" />
              <button type="submit" className="btn btn-primary btn-sm">作成</button>
              <button type="button" className="btn btn-ghost btn-sm" onClick={() => setNewFolderOpen(false)}>取消</button>
            </form>
          )}

          {browse.kind === 'set' && selectedSet && !selectedGroup && (
            <SetGroups set={selectedSet} laws={lib.laws} onOpen={(group) => openGroup(selectedSet, group)} />
          )}

          {browse.kind === 'set' && selectedSet && selectedGroup && (
            <div className="space-y-1">
              {selectedGroup.items
                .filter((item) => !query.trim() || item.lawTitle.toLowerCase().includes(query.trim().toLowerCase()))
                .map((item) => {
                  const autoLatest = selectedSet.readOnly || item.autoLatest === true;
                  const law = autoLatest
                    ? findLatestDownloadedLaw(lib.laws, item.lawTitle)
                    : item.lawId
                      ? lib.laws.find((l) => l.filename === item.lawId) ??
                        findDownloadedLaw(lib.laws, item.lawTitle)
                      : findLatestDownloadedLaw(lib.laws, item.lawTitle);
                  const status: BadgeStatus | null = autoLatest
                    ? 'auto'
                    : revisionStatus(law, lib.laws);
                  return (
                    <div
                      key={item.uuid}
                      className="flex select-none items-center gap-2 rounded-md px-2 py-2 hover:bg-surface-muted"
                      onContextMenu={(e) => {
                        e.preventDefault();
                        void openVersionPicker(selectedSet, item);
                      }}
                    >
                      <Icon name="book" size={16} className="shrink-0 text-accent" />
                      <button
                        type="button"
                        onClick={() => void opener.openInSet(item.lawTitle, item.lawId, autoLatest).catch((e) => alert(String(e)))}
                        className="min-w-0 flex-1 text-left"
                      >
                        <span className="block truncate font-medium text-ink">{item.lawTitle}</span>
                        <span className="flex flex-wrap items-center gap-1.5 text-sm text-muted">
                          {setItemStatus(law)}
                          <RevisionBadge status={status} />
                        </span>
                      </button>
                      <button
                        type="button"
                        onClick={() => void openVersionPicker(selectedSet, item)}
                        className="icon-btn h-9 w-9"
                        aria-label={`${item.lawTitle} の版を選ぶ`}
                        title="版を選ぶ（長押しでも開けます）"
                        data-testid="set-item-revisions"
                      >
                        <Icon name="history" size={15} />
                      </button>
                      <button
                        type="button"
                        onClick={() => void opener.openInSet(item.lawTitle, item.lawId, autoLatest).catch((e) => alert(String(e)))}
                        onContextMenu={(e) => {
                          e.preventDefault();
                          void openVersionPicker(selectedSet, item);
                        }}
                        className="btn btn-ghost btn-sm"
                        title="長押しで版を選択"
                      >
                        {law ? '開く' : '取得して開く'}
                      </button>
                    </div>
                  );
                })}
            </div>
          )}

          {browse.kind === 'library' && filteredFolders.length === 0 && filteredLaws.length === 0 && totalLaws === 0 && (
            <div className="grid place-items-center px-6 py-20 text-center">
              <span className="mb-4 grid h-12 w-12 place-items-center rounded-full bg-accent-soft text-accent">
                <Icon name="book" size={24} />
              </span>
              <h2 className="text-lg font-semibold text-ink">まだ法令がありません</h2>
              <p className="mt-1 max-w-md text-base text-muted">「法令を追加」から e-Gov を検索して、最初の法令をダウンロードしてください。</p>
              <button type="button" onClick={() => setAddOpen(true)} className="btn btn-primary mt-6">
                <Icon name="plus" size={18} />
                法令を追加
              </button>
            </div>
          )}

          {browse.kind === 'library' && (filteredFolders.length > 0 || filteredLaws.length > 0) && (
            <div className={viewMode === 'grid' ? 'grid grid-cols-1 gap-2 sm:grid-cols-2 lg:grid-cols-3' : 'space-y-1'}>
              {filteredFolders.map((folder) => (
                <div
                  key={folder.uuid}
                  onDragOver={(e) => {
                    if (!e.dataTransfer.types.includes('application/x-law-filename')) return;
                    e.preventDefault();
                    setDropPath(folder.path);
                  }}
                  onDragLeave={() => { if (dropPath === folder.path) setDropPath(null); }}
                  onDrop={(e) => onDropLaw(folder.path, e)}
                  className={`flex items-center gap-2 rounded-md px-2 py-2 ${dropPath === folder.path ? 'bg-accent-soft outline outline-1 outline-accent/40' : 'hover:bg-surface-muted'}`}
                >
                  <Icon name="folder" size={16} className="shrink-0 text-accent" />
                  {renamingUuid === folder.uuid ? (
                    <form
                      onSubmit={(e) => {
                        e.preventDefault();
                        const title = renameValue.trim();
                        if (title) renameFolderMut.mutate({ uuid: folder.uuid, title });
                        setRenamingUuid(null);
                      }}
                      className="flex flex-1 items-center gap-2"
                    >
                      <input autoFocus value={renameValue} onChange={(e) => setRenameValue(e.target.value)} className="input h-9 flex-1" />
                      <button type="submit" className="btn btn-primary btn-sm">保存</button>
                    </form>
                  ) : (
                    <button type="button" onClick={() => openLibrary(folder.uuid)} className="min-w-0 flex-1 text-left">
                      <span className="block truncate font-semibold text-ink">{folder.title}</span>
                      <span className="text-sm text-muted">{childFolders(lib.folders, folder.uuid).length} フォルダ · {lawsInPath(lib.laws, folder.path).length} 法令</span>
                    </button>
                  )}
                  <button type="button" onClick={() => { setRenamingUuid(folder.uuid); setRenameValue(folder.title); }} className="icon-btn h-9 w-9" aria-label={`${folder.title} の名前を変更`}>
                    <Icon name="edit" size={15} />
                  </button>
                  <button
                    type="button"
                    onClick={() => { if (window.confirm(`フォルダ「${folder.title}」を削除しますか?`)) deleteFolderMut.mutate(folder.uuid); }}
                    className="icon-btn h-9 w-9 text-danger hover:bg-danger-soft hover:text-danger"
                    aria-label={`${folder.title} を削除`}
                  >
                    <Icon name="trash" size={15} />
                  </button>
                </div>
              ))}
              {filteredLaws.map((law) => (
                <div
                  key={law.uuid}
                  draggable
                  onDragStart={(e) => {
                    e.dataTransfer.effectAllowed = 'move';
                    e.dataTransfer.setData('application/x-law-filename', law.filename);
                  }}
                  data-testid="folder-tree-law"
                  className={`group flex items-center gap-2 rounded-md px-2 py-2 ${viewMode === 'grid' ? 'border border-border bg-surface' : 'hover:bg-surface-muted'}`}
                >
                  <button
                    type="button"
                    onClick={() => {
                      void opener.openInSet(law.lawTitle, law.filename, law.autoLatest === true)
                        .catch((e) => alert(String(e)));
                    }}
                    className="min-w-0 flex-1 rounded-md py-1 text-left"
                  >
                    <span className="block truncate font-medium text-ink">{law.lawTitle}</span>
                    <span className="flex flex-wrap items-center gap-1.5 text-sm text-muted">
                      {law.lawNum}
                      <RevisionBadge
                        status={law.autoLatest ? 'auto' : revisionStatus(law, lib.laws)}
                      />
                    </span>
                  </button>
                  <button
                    type="button"
                    onClick={() => {
                      if (!window.confirm(`「${law.lawTitle}」を削除しますか?\n(ハイライト等は保持されます)`)) return;
                      deleteLawMut.mutate(law.filename);
                    }}
                    className="icon-btn h-9 w-9 text-danger opacity-0 hover:bg-danger-soft hover:text-danger focus-visible:opacity-100 group-hover:opacity-100"
                    data-testid="folder-tree-law-delete"
                    aria-label={`${law.lawTitle} を削除`}
                  >
                    <Icon name="trash" size={15} />
                  </button>
                </div>
              ))}
            </div>
          )}
        </div>
      </main>

      {editingSet && (
        <RoppoSetEditor
          open
          set={editingSet}
          onClose={() => {
            setEditingSet(null);
            void queryClient.invalidateQueries({ queryKey: ['roppoSets'] });
          }}
          onDeleted={() => {
            setEditingSet(null);
            setBrowse({ kind: 'library', folderUuid: null });
            void queryClient.invalidateQueries({ queryKey: ['roppoSets'] });
          }}
        />
      )}
      {versionTarget && (
        <LawRevisionsModal
          open
          lawId={versionTarget.baseLawId}
          lawTitle={versionTarget.item.lawTitle}
          lawNum={versionTarget.lawNum}
          pinnedRevisionId={versionTarget.item.lawId ?? null}
          autoLatest={versionTarget.set.readOnly || versionTarget.item.autoLatest === true}
          canSetAutoLatest={
            !versionTarget.set.readOnly && versionTarget.set.uuid !== MY_SELECT_ID
          }
          onAutoLatest={() => applyAutoLatest(versionTarget)}
          onSelectRevision={(revisionId) => applyRevision(versionTarget, revisionId)}
          onClose={() => setVersionTarget(null)}
        />
      )}
      <AddLawModal open={addOpen} onClose={() => setAddOpen(false)} />
    </div>
  );
}

function SetGroups({ set, laws, onOpen }: { set: RoppoSet; laws: DownloadedLaw[]; onOpen: (group: RoppoGroup) => void }) {
  return (
    <div className="space-y-1">
      {set.groups.map((group) => {
        const downloaded = group.items.filter((item) => findDownloadedLaw(laws, item.lawTitle)).length;
        return (
          <button key={group.uuid} type="button" onClick={() => onOpen(group)} className="flex w-full items-center gap-3 rounded-md px-2 py-3 text-left hover:bg-surface-muted">
            <Icon name="folder" size={18} className="shrink-0 text-accent" />
            <span className="min-w-0 flex-1">
              <span className="block truncate font-semibold text-ink">{group.title}</span>
              <span className="text-sm text-muted">{downloaded} / {group.items.length} 法令を取得済み</span>
            </span>
            <Icon name="chevron" size={16} className="text-muted" />
          </button>
        );
      })}
      {set.groups.length === 0 && <p className="px-2 py-8 text-sm text-muted">グループがありません。</p>}
    </div>
  );
}

function Breadcrumb({
  browse, set, group, folder, folders, onOpenSet, onOpenGroup, onOpenFolder,
}: {
  browse: Browse; set: RoppoSet | null; group: RoppoGroup | null; folder: Folder | null; folders: Folder[];
  onOpenSet: () => void; onOpenGroup: () => void; onOpenFolder: (uuid: string | null) => void;
}) {
  if (browse.kind === 'set' && set) {
    return (
      <div className="flex min-w-0 items-center gap-1 text-sm">
        <button type="button" onClick={onOpenSet} className="truncate font-semibold text-ink hover:underline">{set.name}</button>
        {group && <><span className="text-muted">/</span><button type="button" onClick={onOpenGroup} className="truncate text-ink hover:underline">{group.title}</button></>}
      </div>
    );
  }
  const trail = ancestors(folders, folder);
  return (
    <div className="flex min-w-0 items-center gap-1 text-sm">
      <button type="button" onClick={() => onOpenFolder(null)} className="font-semibold text-ink hover:underline">{MY_SELECT_NAME}</button>
      {trail.map((f) => (
        <span key={f.uuid} className="flex min-w-0 items-center gap-1">
          <span className="text-muted">/</span>
          <button type="button" onClick={() => onOpenFolder(f.uuid)} className="truncate text-ink hover:underline">{f.title}</button>
        </span>
      ))}
    </div>
  );
}
