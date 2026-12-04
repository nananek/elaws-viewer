import { useMemo, useState } from 'react';
import { Link } from '@tanstack/react-router';
import { useMutation, useQueryClient } from '@tanstack/react-query';
import type { DownloadedLaw } from '@elaws/shared/types';
import {
  type Folder,
  createFolderApi,
  deleteFolderApi,
  renameFolderApi,
  setLawFolderApi,
} from '../api/folders.js';
import { deleteLaw } from '../api/laws.js';
import { Icon } from './Icon.js';

interface Props {
  folders: Folder[];
  laws: DownloadedLaw[];
}

interface FolderNode {
  folder: Folder | null;
  children: FolderNode[];
  laws: DownloadedLaw[];
}

const ROOT_PATH = '/';
const UNCATEGORIZED_PATH = '__uncategorized__';

function buildTree(folders: Folder[], laws: DownloadedLaw[]): FolderNode {
  const byParent = new Map<string | null, Folder[]>();
  for (const f of folders) {
    const key = f.parentUuid ?? null;
    if (!byParent.has(key)) byParent.set(key, []);
    byParent.get(key)!.push(f);
  }
  for (const arr of byParent.values()) {
    arr.sort((a, b) => a.order - b.order || a.title.localeCompare(b.title, 'ja'));
  }

  const byPath = new Map<string, DownloadedLaw[]>();
  for (const law of laws) {
    const p = law.filepath || ROOT_PATH;
    if (!byPath.has(p)) byPath.set(p, []);
    byPath.get(p)!.push(law);
  }
  for (const arr of byPath.values()) {
    arr.sort((a, b) => a.lawTitle.localeCompare(b.lawTitle, 'ja'));
  }

  const coveredPaths = new Set<string>([ROOT_PATH]);

  function makeNode(folder: Folder | null): FolderNode {
    const path = folder?.path ?? ROOT_PATH;
    coveredPaths.add(path);
    const childFolders = byParent.get(folder?.uuid ?? null) ?? [];
    return {
      folder,
      children: childFolders.map(makeNode),
      laws: byPath.get(path) ?? [],
    };
  }

  const tree = makeNode(null);

  const orphans: DownloadedLaw[] = [];
  for (const [p, arr] of byPath) {
    if (!coveredPaths.has(p)) orphans.push(...arr);
  }
  if (orphans.length > 0) {
    orphans.sort((a, b) => a.lawTitle.localeCompare(b.lawTitle, 'ja'));
    tree.children.push({
      folder: {
        uuid: UNCATEGORIZED_PATH,
        title: '未分類',
        parentUuid: null,
        order: Number.MAX_SAFE_INTEGER,
        path: UNCATEGORIZED_PATH,
        createdAt: '',
        updatedAt: '',
      },
      children: [],
      laws: orphans,
    });
  }
  return tree;
}

export function FolderTree({ folders, laws }: Props) {
  const queryClient = useQueryClient();
  const [renameTarget, setRenameTarget] = useState<string | null>(null);
  const [renameValue, setRenameValue] = useState('');
  const [dropTargetPath, setDropTargetPath] = useState<string | null>(null);

  const root = useMemo(() => buildTree(folders, laws), [folders, laws]);

  const createMut = useMutation({
    mutationFn: (input: { title: string; parentUuid: string | null }) =>
      createFolderApi(input),
    onSuccess: () => queryClient.invalidateQueries({ queryKey: ['folders'] }),
  });
  const renameMut = useMutation({
    mutationFn: ({ uuid, title }: { uuid: string; title: string }) =>
      renameFolderApi(uuid, title),
    onSuccess: () => queryClient.invalidateQueries({ queryKey: ['folders'] }),
  });
  const deleteMut = useMutation({
    mutationFn: deleteFolderApi,
    onSuccess: () => queryClient.invalidateQueries({ queryKey: ['folders'] }),
  });
  const moveMut = useMutation({
    mutationFn: ({ filename, path }: { filename: string; path: string }) =>
      setLawFolderApi(filename, path),
    onSuccess: () => queryClient.invalidateQueries({ queryKey: ['laws'] }),
  });
  const deleteLawMut = useMutation({
    mutationFn: (filename: string) => deleteLaw(filename),
    onSuccess: () => queryClient.invalidateQueries({ queryKey: ['laws'] }),
  });

  function onDropLaw(targetPath: string, e: React.DragEvent) {
    e.preventDefault();
    const filename = e.dataTransfer.getData('application/x-law-filename');
    if (!filename) return;
    moveMut.mutate({ filename, path: targetPath });
    setDropTargetPath(null);
  }

  function renderNode(node: FolderNode, depth: number) {
    const path = node.folder?.path ?? ROOT_PATH;
    const isSynthetic = node.folder?.uuid === UNCATEGORIZED_PATH;
    const indent = { paddingLeft: `${depth * 1.25}rem` };
    const isDropTarget = dropTargetPath === path;
    return (
      <div key={path} style={indent}>
        <div
          className={`flex flex-wrap items-center gap-1 rounded-md px-1 py-1 ${
            isDropTarget ? 'bg-accent-soft outline outline-1 outline-accent/40' : ''
          }`}
          onDragOver={(e) => {
            if (isSynthetic) return;
            if (!e.dataTransfer.types.includes('application/x-law-filename')) return;
            e.preventDefault();
            e.dataTransfer.dropEffect = 'move';
            setDropTargetPath(path);
          }}
          onDragLeave={() => {
            if (dropTargetPath === path) setDropTargetPath(null);
          }}
          onDrop={(e) => { if (!isSynthetic) onDropLaw(path, e); }}
        >
          {renameTarget === node.folder?.uuid ? (
            <form
              onSubmit={(e) => {
                e.preventDefault();
                renameMut.mutate({ uuid: node.folder!.uuid, title: renameValue });
                setRenameTarget(null);
              }}
              className="flex flex-1 flex-wrap items-center gap-2 py-1"
            >
              <label htmlFor={`rename-${node.folder!.uuid}`} className="sr-only">フォルダ名</label>
              <input
                id={`rename-${node.folder!.uuid}`}
                autoFocus
                value={renameValue}
                onChange={(e) => setRenameValue(e.target.value)}
                className="input max-w-xs"
              />
              <button type="submit" className="btn btn-primary btn-sm">保存</button>
              <button type="button" onClick={() => setRenameTarget(null)} className="btn btn-ghost btn-sm">
                取消
              </button>
            </form>
          ) : (
            <>
              <span className="inline-flex min-w-0 items-center gap-1.5 py-1 font-semibold text-ink">
                <Icon
                  name={isSynthetic ? 'archive' : node.folder ? 'folder' : 'home'}
                  size={16}
                  className="shrink-0 text-accent"
                />
                <span className="truncate">
                  {isSynthetic ? node.folder!.title : node.folder ? node.folder.title : 'ルート'}
                </span>
              </span>
              {!isSynthetic && (
                <button
                  type="button"
                  onClick={() =>
                    createMut.mutate({
                      title: '新規フォルダ',
                      parentUuid: node.folder?.uuid ?? null,
                    })
                  }
                  className="btn btn-ghost btn-sm"
                  title="子フォルダを追加"
                >
                  <Icon name="plus" size={14} />
                  子フォルダ
                </button>
              )}
              {node.folder && !isSynthetic && (
                <>
                  <button
                    type="button"
                    onClick={() => {
                      setRenameTarget(node.folder!.uuid);
                      setRenameValue(node.folder!.title);
                    }}
                    className="btn btn-ghost btn-sm"
                  >
                    名前変更
                  </button>
                  <button
                    type="button"
                    onClick={() => {
                      if (!confirm(`フォルダ「${node.folder!.title}」を削除しますか?`)) return;
                      deleteMut.mutate(node.folder!.uuid);
                    }}
                    className="btn btn-ghost btn-sm text-danger hover:bg-danger-soft hover:text-danger"
                  >
                    削除
                  </button>
                </>
              )}
            </>
          )}
        </div>

        <ul className="ml-5 border-l border-border pl-2">
          {node.laws.map((law) => (
            <li
              key={law.uuid}
              draggable
              onDragStart={(e) => {
                e.dataTransfer.effectAllowed = 'move';
                e.dataTransfer.setData('application/x-law-filename', law.filename);
              }}
              data-testid="folder-tree-law"
              className="group flex items-center gap-1"
            >
              <Link
                to="/law/$lawId"
                params={{ lawId: law.filename }}
                draggable={false}
                className="min-w-0 flex-1 rounded-md px-2 py-2 text-base text-ink hover:bg-surface-muted"
              >
                <span className="flex flex-wrap items-baseline justify-between gap-x-3 gap-y-0.5">
                  <span className="truncate font-medium">{law.lawTitle}</span>
                  <span className="text-sm text-muted">{law.lawNum}</span>
                </span>
              </Link>
              <button
                type="button"
                onClick={() => {
                  if (!confirm(`「${law.lawTitle}」を削除しますか?\n(ハイライト等は保持されます)`)) return;
                  deleteLawMut.mutate(law.filename);
                }}
                className="btn btn-ghost btn-sm text-danger opacity-0 hover:bg-danger-soft hover:text-danger focus-visible:opacity-100 group-hover:opacity-100"
                title="この法令を一覧から削除"
                data-testid="folder-tree-law-delete"
                aria-label={`${law.lawTitle} を削除`}
              >
                削除
              </button>
            </li>
          ))}
        </ul>
        {node.children.map((child) => renderNode(child, depth + 1))}
      </div>
    );
  }

  return (
    <div className="space-y-1" data-testid="folder-tree">
      {renderNode(root, 0)}
    </div>
  );
}
