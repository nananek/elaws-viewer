import { useEffect, useMemo } from 'react';
import { useNavigate } from '@tanstack/react-router';
import { useQuery, useQueryClient } from '@tanstack/react-query';
import type { DownloadedLaw } from '@elaws/shared/types';
import type { Folder as LibraryFolder } from '../api/folders.js';
import { fetchLaws, openLawTemporarily, downloadLaw, searchLawsRemote } from '../api/laws.js';
import { fetchFolders } from '../api/folders.js';
import {
  ensureBuiltinRoppoSets,
  fetchRoppoSets,
  type RoppoSet,
} from '../api/roppoSets.js';
import { useTabs } from './tabs.js';
import { latestInForceFilename } from '@elaws/shared/revision';
import { create } from 'zustand';

const SELECTED_KEY = 'elaws.roppoSetId';

export const MY_SELECT_ID = 'my-select';
export const MY_SELECT_NAME = 'マイセレクト六法';

export const useRoppoSelection = create<{
  selectedId: string;
  select: (id: string) => void;
}>((set) => ({
  selectedId: localStorage.getItem(SELECTED_KEY) ?? '',
  select: (id) => {
    localStorage.setItem(SELECTED_KEY, id);
    set({ selectedId: id });
  },
}));

export function normalizeLawTitle(title: string): string {
  return title.replace(/（[^）]*）/g, '').replace(/[\s\u3000]/g, '');
}

export function findDownloadedLaw(
  laws: DownloadedLaw[] | undefined,
  title: string,
): DownloadedLaw | undefined {
  const needle = normalizeLawTitle(title);
  return laws?.find((law) => normalizeLawTitle(law.lawTitle) === needle);
}

/** The latest already-enforced download for a title. Official sets open the
 *  current e-Gov revision, so their status badge must not point at an older
 *  download that merely happens to come first in the list. */
export function findLatestDownloadedLaw(
  laws: DownloadedLaw[] | undefined,
  title: string,
): DownloadedLaw | undefined {
  const needle = normalizeLawTitle(title);
  const matches = laws?.filter((law) => normalizeLawTitle(law.lawTitle) === needle) ?? [];
  if (matches.length <= 1) return matches[0];
  const latest = latestInForceFilename(matches.map((law) => law.filename));
  return matches.find((law) => law.filename === latest) ?? matches[0];
}

/** Seed the official sets once. マイセレクト六法 is a view over the
 *  downloaded library and is added by useRoppoLibrary, not persisted as a
 *  virtual set. */
export function useRoppoBootstrap(): void {
  const queryClient = useQueryClient();
  useEffect(() => {
    let cancelled = false;
    void (async () => {
      try {
        const ensured = await ensureBuiltinRoppoSets();
        if (cancelled) return;
        queryClient.setQueryData(['roppoSets'], {
          ...ensured,
          sets: ensured.sets.map(normalizeRoppoSet),
        });
      } catch (e) {
        console.warn('[roppo] bootstrap failed:', e);
      }
    })();
    return () => {
      cancelled = true;
    };
  }, [queryClient]);
}

function normalizeLibraryPath(path: string | null | undefined): string {
  const trimmed = (path ?? '').trim().replace(/^\/+|\/+$/g, '');
  return trimmed ? `/${trimmed}/` : '/';
}

/**
 * マイセレクト六法 is the user's library: folders become groups and each
 * downloaded revision becomes an item. Nothing is copied or synced.
 */
export function buildMySelectSet(
  laws: DownloadedLaw[],
  folders: LibraryFolder[],
): RoppoSet {
  const sortedFolders = [...folders].sort(
    (a, b) => a.path.localeCompare(b.path) || a.title.localeCompare(b.title, 'ja'),
  );
  const knownPaths = new Set(sortedFolders.map((folder) => normalizeLibraryPath(folder.path)));
  const groups = sortedFolders.map((folder) => {
    const path = normalizeLibraryPath(folder.path);
    const items = laws
      .filter((law) => normalizeLibraryPath(law.filepath) === path)
      .sort((a, b) => a.lawTitle.localeCompare(b.lawTitle, 'ja'))
      .map((law, index) => ({
        uuid: law.uuid,
        lawTitle: law.lawTitle,
        lawId: law.filename,
        autoLatest: law.autoLatest === true,
        order: index,
      }));
    return {
      uuid: folder.uuid,
      title: folder.title,
      order: folder.order,
      items,
    };
  });
  const uncategorized = laws
    .filter((law) => !knownPaths.has(normalizeLibraryPath(law.filepath)))
    .sort((a, b) => a.lawTitle.localeCompare(b.lawTitle, 'ja'))
    .map((law, index) => ({
      uuid: law.uuid,
      lawTitle: law.lawTitle,
      lawId: law.filename,
      autoLatest: law.autoLatest === true,
      order: index,
    }));
  if (uncategorized.length > 0) {
    groups.push({
      uuid: 'my-select-uncategorized',
      title: '未分類',
      order: 9999,
      items: uncategorized,
    });
  }
  return {
    uuid: MY_SELECT_ID,
    slug: 'my-select',
    name: MY_SELECT_NAME,
    builtin: false,
    readOnly: false,
    order: -1,
    groups,
    createdAt: '',
    updatedAt: '',
  };
}

export interface RoppoLibrary {
  sets: RoppoSet[];
  selectedSet: RoppoSet | null;
  selectedId: string;
  selectSet: (id: string) => void;
  laws: DownloadedLaw[];
  folders: Awaited<ReturnType<typeof fetchFolders>>['folders'];
  isLoading: boolean;
}

/** The Go JSON encoder emits `null` for a nil slice; normalize so every
 * consumer can treat groups/items as arrays. */
export function normalizeRoppoSet(set: RoppoSet): RoppoSet {
  return {
    ...set,
    groups: (set.groups ?? []).map((group) => ({
      ...group,
      items: group.items ?? [],
    })),
  };
}

export function useRoppoLibrary(): RoppoLibrary {
  const setsQuery = useQuery({ queryKey: ['roppoSets'], queryFn: fetchRoppoSets });
  const lawsQuery = useQuery({ queryKey: ['laws'], queryFn: fetchLaws });
  const foldersQuery = useQuery({ queryKey: ['folders'], queryFn: fetchFolders });
  const laws = lawsQuery.data?.laws ?? [];
  const folders = foldersQuery.data?.folders ?? [];
  const serverSets = useMemo(
    () =>
      (setsQuery.data?.sets ?? [])
        .map(normalizeRoppoSet)
        // The old migration copied the library into a virtual custom set.
        // マイセレクト六法 is now generated from the real library instead.
        .filter((set) => !(set.name === MY_SELECT_NAME && !set.readOnly)),
    [setsQuery.data],
  );
  const mySelect = useMemo(() => buildMySelectSet(laws, folders), [laws, folders]);
  const sets = useMemo(() => [mySelect, ...serverSets], [mySelect, serverSets]);
  const selectedId = useRoppoSelection((s) => s.selectedId);
  const selectSet = useRoppoSelection((s) => s.select);

  useEffect(() => {
    // Wait for a successful server response before deciding that the stored id
    // is stale. Otherwise the first render (my-select only), or a temporary
    // network error, would overwrite the saved choice.
    if (!setsQuery.isSuccess) return;
    if (sets.length === 0) return;
    if (sets.some((set) => set.uuid === selectedId)) return;
    selectSet(MY_SELECT_ID);
  }, [sets, selectedId, selectSet, setsQuery.isSuccess]);

  return {
    sets,
    selectedSet: sets.find((set) => set.uuid === selectedId) ?? mySelect,
    selectedId,
    selectSet,
    laws,
    folders,
    isLoading: setsQuery.isLoading || lawsQuery.isLoading || foldersQuery.isLoading,
  };
}

/** Resolve a set item to the current e-Gov law. If the item already has a
 * lawId, use it. Otherwise search by the exact official title. */
export async function resolveLawId(title: string, lawId?: string | null): Promise<string> {
  if (lawId) return lawId;
  const hits = await searchLawsRemote(title);
  const needle = normalizeLawTitle(title);
  const exact = hits.laws.find(
    (hit) => normalizeLawTitle(hit.revision_info.law_title) === needle,
  );
  if (!exact) {
    throw new Error(`e-Gov に「${title}」が見つかりませんでした`);
  }
  return exact.law_info.law_id;
}

export function useLawOpener() {
  const navigate = useNavigate();
  const queryClient = useQueryClient();

  async function downloadAndOpen(
    lawId: string,
    revisionId?: string,
    auto = false,
  ): Promise<void> {
    const result = await downloadLaw(lawId, revisionId);
    await queryClient.invalidateQueries({ queryKey: ['laws'] });
    void navigate({
      to: '/law/$lawId',
      params: { lawId: result.lawId },
      search: { auto: auto || undefined },
    });
  }

  /**
   * Open a set item.
   * - `latest=true` (official sets / 自動最新 items): resolve the current
   *   e-Gov revision and open that exact revision, even when an older
   *   download exists.
   * - `lawId` (マイセレクト / pinned custom items): open that exact filename.
   * - otherwise: use the first downloaded match, or download the current law.
   */
  async function openInSet(
    title: string,
    lawId?: string | null,
    latest = false,
  ): Promise<void> {
    const laws = queryClient.getQueryData<Awaited<ReturnType<typeof fetchLaws>>>(['laws'])?.laws;

    if (latest) {
      const hits = await searchLawsRemote(title);
      const needle = normalizeLawTitle(title);
      const current = hits.laws.find(
        (hit) => normalizeLawTitle(hit.revision_info.law_title) === needle,
      );
      if (current) {
        const revisionId = current.revision_info.law_revision_id;
        const downloaded = laws?.find((law) => law.filename.includes(revisionId));
        if (downloaded) {
          void navigate({
            to: '/law/$lawId',
            params: { lawId: downloaded.filename },
            search: { auto: true },
          });
          return;
        }
        await downloadAndOpen(current.law_info.law_id, revisionId, true);
        return;
      }
    }

    if (lawId) {
      const exact = laws?.find((law) => law.filename === lawId);
      if (exact) {
        void navigate({
          to: '/law/$lawId',
          params: { lawId: exact.filename },
          search: { auto: undefined },
        });
        return;
      }
    }

    if (!latest) {
      const downloaded = findDownloadedLaw(laws, title);
      if (downloaded) {
        void navigate({
          to: '/law/$lawId',
          params: { lawId: downloaded.filename },
          search: { auto: undefined },
        });
        return;
      }
    }
    await downloadAndOpen(await resolveLawId(title, lawId), undefined, latest);
  }

  async function openTemporary(title: string, lawId?: string | null): Promise<void> {
    const resolved = await resolveLawId(title, lawId);
    const result = await openLawTemporarily(resolved);
    useTabs.getState().open({ lawId: result.lawId, title: result.lawTitle });
    void navigate({
      to: '/law/$lawId',
      params: { lawId: result.lawId },
      search: { auto: undefined },
    });
  }

  return { openInSet, openTemporary };
}
