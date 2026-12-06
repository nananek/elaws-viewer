import { useEffect, useMemo, useRef, useState } from 'react';
import { useMatchRoute, useNavigate } from '@tanstack/react-router';
import { findDownloadedLaw, normalizeLawTitle, useLawOpener, useRoppoLibrary } from '../state/roppo.js';
import { useTabs } from '../state/tabs.js';
import type { RoppoGroup, RoppoSet } from '../api/roppoSets.js';
import { Icon } from './Icon.js';
import { Modal } from './Modal.js';

interface Props {
  open: boolean;
  onClose: () => void;
  onSearchAll: (q: string) => void;
}

export function RoppoSetModal({ open, onClose, onSearchAll }: Props) {
  const lib = useRoppoLibrary();
  const opener = useLawOpener();
  const tabs = useTabs((s) => s.tabs);
  const closeTab = useTabs((s) => s.close);
  const navigate = useNavigate();
  const matchRoute = useMatchRoute();
  const lawMatch = matchRoute({ to: '/law/$lawId' });
  const currentLawId = lawMatch && 'lawId' in lawMatch ? lawMatch.lawId : null;
  const currentLaw = lib.laws.find((l) => l.filename === currentLawId);
  // Temporary laws are not in the library; fall back to the open tab title.
  const currentTitle =
    currentLaw?.lawTitle ?? tabs.find((tab) => tab.lawId === currentLawId)?.title ?? null;

  const [expandedGroups, setExpandedGroups] = useState<Set<string>>(new Set());
  const [opening, setOpening] = useState<string | null>(null);
  const [q, setQ] = useState('');
  const rowRef = useRef<HTMLDivElement | null>(null);
  const centeredRef = useRef<string | null>(null);

  const set = lib.selectedSet;

  const setLawTitles = useMemo(() => {
    if (!set) return new Set<string>();
    return new Set(
      set.groups.flatMap((g) => g.items.map((item) => normalizeLawTitle(item.lawTitle))),
    );
  }, [set]);

  const temporaryTabs = tabs.filter((tab) => {
    const law = lib.laws.find((l) => l.filename === tab.lawId);
    const title = law?.lawTitle ?? tab.title;
    return !setLawTitles.has(normalizeLawTitle(title));
  });
  const needle = q.trim();
  const visibleTabs = needle
    ? temporaryTabs.filter((tab) =>
        tab.title.includes(needle) ||
        (lib.laws.find((l) => l.filename === tab.lawId)?.lawTitle.includes(needle) ?? false),
      )
    : temporaryTabs;

  const searchHits = useMemo(() => {
    if (!needle || !set) return [];
    const norm = normalizeLawTitle(needle).toLowerCase();
    const seen = new Set<string>();
    const out: Array<{ item: (typeof set.groups)[number]['items'][number]; groupTitle: string }> = [];
    for (const group of set.groups) {
      for (const item of group.items) {
        const normalized = normalizeLawTitle(item.lawTitle);
        if (!normalized.toLowerCase().includes(norm) && !item.lawTitle.includes(needle)) continue;
        if (seen.has(normalized)) continue;
        seen.add(normalized);
        out.push({ item, groupTitle: group.title });
      }
    }
    return out;
  }, [needle, set]);

  useEffect(() => {
    if (!open) setQ('');
  }, [open]);

  // Open the group that contains the current law whenever the modal opens.
  useEffect(() => {
    if (!open || !set) return;
    if (currentTitle) {
      const group = set.groups.find((g) =>
        g.items.some((item) => normalizeLawTitle(item.lawTitle) === normalizeLawTitle(currentTitle)),
      );
      if (group) {
        setExpandedGroups((prev) => {
          if (prev.has(group.uuid)) return prev;
          const next = new Set(prev);
          next.add(group.uuid);
          return next;
        });
      }
    }
  }, [open, set, currentTitle]);

  // Center the current law once when the sheet opens (or the set changes).
  // Do not re-center on every group toggle; that made expansion jump back to
  // the current law and look like it grew upward.
  useEffect(() => {
    if (!open) {
      centeredRef.current = null;
      return;
    }
    if (!currentTitle) return;
    const key = `${set?.uuid ?? ''}:${currentLawId ?? ''}`;
    if (centeredRef.current === key) return;
    const t = window.setTimeout(() => {
      if (!rowRef.current) return;
      rowRef.current.scrollIntoView({ block: 'center', behavior: 'auto' });
      centeredRef.current = key;
    }, 30);
    return () => window.clearTimeout(t);
  }, [open, set?.uuid, currentLawId, currentTitle, expandedGroups]);

  if (!set) {
    return (
      <Modal open={open} onClose={onClose} labelledBy="roppo-tab-title" testId="roppo-set-modal" className="max-w-2xl">
        <div className="dialog-header">
          <h2 id="roppo-tab-title" className="text-base font-bold text-ink">タブ</h2>
          <button type="button" onClick={onClose} className="icon-btn ml-auto" aria-label="閉じる"><Icon name="close" size={18} /></button>
        </div>
        <div className="dialog-body text-sm text-muted">六法セットを読み込み中…</div>
      </Modal>
    );
  }

  async function openItem(title: string, lawId?: string | null, autoLatest = false) {
    setOpening(title);
    try {
      await opener.openInSet(
        title,
        lawId,
        (lib.selectedSet?.readOnly ?? false) || autoLatest,
      );
      onClose();
    } catch (e) {
      alert(String(e));
    } finally {
      setOpening(null);
    }
  }

  function toggleGroup(group: RoppoGroup) {
    setExpandedGroups((prev) => {
      const next = new Set(prev);
      if (next.has(group.uuid)) next.delete(group.uuid); else next.add(group.uuid);
      return next;
    });
  }

  return (
    <Modal open={open} onClose={onClose} labelledBy="roppo-tab-title" testId="roppo-set-modal" className="max-w-2xl">
      <div className="dialog-header">
        <h2 id="roppo-tab-title" className="text-base font-bold text-ink">タブ</h2>
        <button type="button" onClick={onClose} className="icon-btn ml-auto" aria-label="閉じる"><Icon name="close" size={18} /></button>
      </div>

      <div className="border-b border-border p-3">
        <div className="flex flex-wrap gap-1.5" data-testid="roppo-set-switcher">
          {lib.sets.map((s) => (
            <button
              key={s.uuid}
              type="button"
              onClick={() => lib.selectSet(s.uuid)}
              className={`rounded-full border px-3 py-1.5 text-sm ${
                s.uuid === set.uuid
                  ? 'border-accent bg-accent-soft font-semibold text-accent-strong'
                  : 'border-border bg-surface text-muted hover:text-ink'
              }`}
              data-testid={`roppo-tab-set-${s.slug || s.uuid}`}
            >
              {s.name}
              {s.readOnly && <span className="ml-1 text-[0.7em]">固定</span>}
            </button>
          ))}
        </div>
        <label htmlFor="roppo-set-search" className="sr-only">法令名</label>
        <input
          id="roppo-set-search"
          type="search"
          value={q}
          onChange={(e) => setQ(e.target.value)}
          placeholder="法令名で検索"
          className="input mt-2 h-10"
          data-testid="roppo-set-search"
        />
      </div>

      <div className="min-h-0 flex-1 overflow-y-auto p-2">
        {visibleTabs.length > 0 && (
          <section className="mb-2">
            <h3 className="px-2 py-1 text-xs font-semibold uppercase tracking-wide text-muted">一時タブ</h3>
            {visibleTabs.map((tab) => {
              const active = tab.lawId === currentLawId;
              return (
                <div
                  key={tab.lawId}
                  data-tab-law-id={tab.lawId}
                  data-active={active ? '1' : '0'}
                  ref={active ? rowRef : undefined}
                  className={`flex items-center gap-2 rounded-md px-2 py-1.5 ${active ? 'bg-accent-soft' : 'hover:bg-surface-muted'}`}
                >
                  <button
                    type="button"
                    onClick={() => {
                      void navigate({
                        to: '/law/$lawId',
                        params: { lawId: tab.lawId },
                        search: { auto: undefined },
                      });
                      onClose();
                    }}
                    className="min-w-0 flex-1 truncate text-left text-sm text-ink"
                  >
                    {tab.title}
                  </button>
                  <button
                    type="button"
                    onClick={(e) => {
                      e.preventDefault();
                      e.stopPropagation();
                      closeTab(tab.lawId);
                    }}
                    data-tab-close
                    className="inline-flex h-11 w-11 shrink-0 items-center justify-center rounded-md text-muted hover:bg-surface hover:text-ink"
                    aria-label={`タブを閉じる: ${tab.title}`}
                  >
                    <Icon name="close" size={15} />
                  </button>
                </div>
              );
            })}
          </section>
        )}

        {needle ? (
          <section>
            <h3 className="px-2 py-1 text-xs font-semibold uppercase tracking-wide text-muted">
              セット内の法令
            </h3>
            {searchHits.map(({ item, groupTitle }) => {
              const downloaded = findDownloadedLaw(lib.laws, item.lawTitle);
              return (
                <div
                  key={item.uuid}
                  className="flex items-center gap-2 rounded-md px-2 py-2 hover:bg-surface-muted"
                >
                  <button
                    type="button"
                    onClick={() => void openItem(item.lawTitle, item.lawId)}
                    disabled={opening === item.lawTitle}
                    className="min-w-0 flex-1 text-left text-sm text-ink disabled:opacity-50"
                  >
                    <span className="block truncate">{item.lawTitle}</span>
                    <span className="text-xs text-muted">{groupTitle}</span>
                  </button>
                  <span className={`text-[0.7rem] ${downloaded ? 'text-muted' : 'text-danger'}`}>
                    {downloaded ? '取得済み' : '未取得'}
                  </span>
                </div>
              );
            })}
            {searchHits.length === 0 && (
              <p className="px-2 py-4 text-sm text-muted">セット内に一致する法令がありません。</p>
            )}
            <button
              type="button"
              onClick={() => onSearchAll(needle)}
              className="mt-2 flex w-full items-center gap-2 rounded-md px-2 py-2 text-left text-sm text-accent hover:bg-surface-muted"
              data-testid="roppo-search-all"
            >
              <Icon name="search" size={15} />
              e-Gov 全体で「{needle}」を検索
            </button>
          </section>
        ) : (
        <section>
          {set.groups.map((group) => {
            const expanded = expandedGroups.has(group.uuid);
            const currentGroup = currentTitle
              ? group.items.some((item) => normalizeLawTitle(item.lawTitle) === normalizeLawTitle(currentTitle))
              : false;
            return (
              <div key={group.uuid} className="mb-1">
                <button
                  type="button"
                  onClick={() => toggleGroup(group)}
                  className={`flex w-full items-center gap-2 rounded-md px-2 py-2 text-left ${
                    currentGroup ? 'bg-accent-soft/40' : 'hover:bg-surface-muted'
                  }`}
                  data-testid="roppo-tab-group"
                >
                  <Icon name={expanded ? 'chevron' : 'chevron'} size={14} className={`text-muted ${expanded ? 'rotate-90' : ''}`} />
                  <Icon name="folder" size={15} className="text-accent" />
                  <span className="min-w-0 flex-1 truncate text-sm font-semibold text-ink">{group.title}</span>
                  <span className="text-xs text-muted">{group.items.length}</span>
                </button>
                {expanded && (
                  <div className="ml-4 border-l border-border pl-2">
                    {group.items.map((item) => {
                      const downloaded = findDownloadedLaw(lib.laws, item.lawTitle);
                      const active = currentTitle
                        ? normalizeLawTitle(item.lawTitle) === normalizeLawTitle(currentTitle)
                        : false;
                      return (
                        <div
                          key={item.uuid}
                          data-set-item={item.uuid}
                          data-active={active ? '1' : '0'}
                          ref={active ? rowRef : undefined}
                          className={`flex items-center gap-2 rounded-md px-2 py-1.5 ${
                            active ? 'bg-accent-soft font-semibold text-accent-strong' : 'hover:bg-surface-muted'
                          }`}
                        >
                          <button
                            type="button"
                            onClick={() => void openItem(item.lawTitle, item.lawId, item.autoLatest)}
                            disabled={opening === item.lawTitle}
                            className="min-w-0 flex-1 truncate text-left text-sm text-ink disabled:opacity-50"
                          >
                            {item.lawTitle}
                          </button>
                          <span className={`text-[0.7rem] ${downloaded ? 'text-muted' : 'text-danger'}`}>
                            {downloaded ? '取得済み' : '未取得'}
                          </span>
                        </div>
                      );
                    })}
                  </div>
                )}
              </div>
            );
          })}
        </section>
        )}
      </div>
    </Modal>
  );
}
