import { useEffect, useMemo } from 'react';
import { useNavigate } from '@tanstack/react-router';
import { useQuery, useQueryClient } from '@tanstack/react-query';
import type { DownloadedLaw } from '@elaws/shared/types';
import { fetchLaws, openLawTemporarily, downloadLaw, searchLawsRemote } from '../api/laws.js';
import { fetchFolders } from '../api/folders.js';
import {
  createRoppoSet,
  ensureBuiltinRoppoSets,
  fetchRoppoSets,
  replaceRoppoSet,
  type RoppoSet,
} from '../api/roppoSets.js';
import { useTabs } from './tabs.js';
import { create } from 'zustand';

const SELECTED_KEY = 'elaws.roppoSetId';
const SEED_KEY = 'elaws.roppoSeeded';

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

/** Seed the official sets once, then migrate the current library into the
 * default custom set (マイセレクト六法) if no custom set exists yet. */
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
        const hasCustom = ensured.sets.some((set) => !set.readOnly);
        if (hasCustom) {
          localStorage.setItem(SEED_KEY, '1');
          return;
        }
        if (localStorage.getItem(SEED_KEY) === '1') return;

        const [laws, folders] = await Promise.all([fetchLaws(), fetchFolders()]);
        const groups = new Map<string, Array<{ lawTitle: string; lawId: string }>>();
        const folderTitleByPath = new Map(folders.folders.map((f) => [f.path, f.title]));
        for (const law of laws.laws) {
          const path = law.filepath || '/';
          const title = folderTitleByPath.get(path) ?? '未分類';
          const items = groups.get(title) ?? [];
          items.push({ lawTitle: law.lawTitle, lawId: law.filename });
          groups.set(title, items);
        }
        const input = {
          name: 'マイセレクト六法',
          groups: [...groups.entries()].map(([title, items]) => ({ title, items })),
        };
        const created = await createRoppoSet(input.name);
        await replaceRoppoSet(created.set.uuid, input);
        localStorage.setItem(SEED_KEY, '1');
        await queryClient.invalidateQueries({ queryKey: ['roppoSets'] });
      } catch (e) {
        console.warn('[roppo] bootstrap failed:', e);
      }
    })();
    return () => {
      cancelled = true;
    };
  }, [queryClient]);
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
  const sets = useMemo(
    () => (setsQuery.data?.sets ?? []).map(normalizeRoppoSet),
    [setsQuery.data],
  );
  const selectedId = useRoppoSelection((s) => s.selectedId);
  const selectSet = useRoppoSelection((s) => s.select);

  useEffect(() => {
    if (sets.length === 0) return;
    if (sets.some((set) => set.uuid === selectedId)) return;
    const fallback = sets.find((set) => !set.readOnly) ?? sets[0]!;
    selectSet(fallback.uuid);
  }, [sets, selectedId, selectSet]);

  return {
    sets,
    selectedSet: sets.find((set) => set.uuid === selectedId) ?? null,
    selectedId,
    selectSet,
    laws: lawsQuery.data?.laws ?? [],
    folders: foldersQuery.data?.folders ?? [],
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

  async function openInSet(title: string, lawId?: string | null): Promise<void> {
    const laws = queryClient.getQueryData<Awaited<ReturnType<typeof fetchLaws>>>(['laws'])?.laws;
    const downloaded = findDownloadedLaw(laws, title);
    if (downloaded) {
      void navigate({ to: '/law/$lawId', params: { lawId: downloaded.filename } });
      return;
    }
    const resolved = await resolveLawId(title, lawId);
    const result = await downloadLaw(resolved);
    await queryClient.invalidateQueries({ queryKey: ['laws'] });
    void navigate({ to: '/law/$lawId', params: { lawId: result.lawId } });
  }

  async function openTemporary(title: string, lawId?: string | null): Promise<void> {
    const resolved = await resolveLawId(title, lawId);
    const result = await openLawTemporarily(resolved);
    useTabs.getState().open({ lawId: result.lawId, title: result.lawTitle });
    void navigate({ to: '/law/$lawId', params: { lawId: result.lawId } });
  }

  return { openInSet, openTemporary };
}
