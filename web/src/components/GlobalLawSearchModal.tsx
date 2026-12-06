import { useEffect, useMemo, useRef, useState } from 'react';
import { useNavigate } from '@tanstack/react-router';
import { useQuery } from '@tanstack/react-query';
import { downloadLaw, fetchLaws, searchLawsRemote } from '../api/laws.js';
import { normalizeLawTitle, useLawOpener, useRoppoLibrary } from '../state/roppo.js';
import { useTabs } from '../state/tabs.js';
import { Icon } from './Icon.js';
import { Modal } from './Modal.js';

interface Props {
  open: boolean;
  onClose: () => void;
  /** Prefill the input when opening from the tab sheet search. */
  initialQuery?: string;
  /** Start in e-Gov-all scope when escalated from the tab sheet. */
  initialScope?: 'set' | 'all';
  /** Optional override for "remote hit clicked" — used by AddLawModal. */
  onRemoteHit?: (lawId: string, lawTitle: string) => void;
}

type Scope = 'set' | 'all';

interface Hit {
  kind: 'set' | 'tab' | 'downloaded' | 'remote';
  /** e-Gov law id or downloaded filename, depending on the kind. */
  lawId?: string;
  /** e-Gov law id stored on a set item (may be absent). */
  setLawId?: string | null;
  autoLatest?: boolean;
  title: string;
  lawNum?: string;
  enforcementDate?: string | null;
  downloaded?: boolean;
  groupTitle?: string;
}

export function GlobalLawSearchModal({ open, onClose, initialQuery, initialScope = 'set', onRemoteHit }: Props) {
  const [q, setQ] = useState('');
  const [debouncedQ, setDebouncedQ] = useState('');
  const [scope, setScope] = useState<Scope>('set');
  const [active, setActive] = useState(0);
  const navigate = useNavigate();
  const inputRef = useRef<HTMLInputElement>(null);
  const tabs = useTabs((s) => s.tabs);
  const lib = useRoppoLibrary();
  const opener = useLawOpener();

  useEffect(() => {
    if (!open) {
      setQ('');
      setDebouncedQ('');
      setActive(0);
      return;
    }
    setQ(initialQuery ?? '');
    setDebouncedQ(initialQuery ?? '');
    setScope(initialScope);
    setActive(0);
    const t = window.setTimeout(() => inputRef.current?.focus(), 0);
    return () => window.clearTimeout(t);
  }, [open, initialQuery, initialScope]);

  useEffect(() => {
    const t = window.setTimeout(() => setDebouncedQ(q.trim()), 300);
    return () => window.clearTimeout(t);
  }, [q]);

  const lawsQuery = useQuery({ queryKey: ['laws'], queryFn: fetchLaws, enabled: open });

  const remoteQuery = useQuery({
    queryKey: ['laws', 'search', debouncedQ],
    queryFn: () => searchLawsRemote(debouncedQ),
    enabled: open && scope === 'all' && debouncedQ.length >= 2,
    staleTime: 30_000,
  });

  const setHits = useMemo<Hit[]>(() => {
    const norm = q.trim();
    if (!norm || !lib.selectedSet) return [];
    const needle = normalizeLawTitle(norm).toLowerCase();
    const seen = new Set<string>();
    const out: Hit[] = [];
    for (const group of lib.selectedSet.groups) {
      for (const item of group.items) {
        const normalized = normalizeLawTitle(item.lawTitle);
        if (!normalized.toLowerCase().includes(needle) && !item.lawTitle.includes(norm)) continue;
        if (seen.has(normalized)) continue;
        seen.add(normalized);
        const downloaded = lib.laws.find(
          (law) => normalizeLawTitle(law.lawTitle) === normalized,
        );
        out.push({
          kind: 'set',
          lawId: downloaded?.filename,
          setLawId: item.lawId,
          autoLatest: item.autoLatest === true,
          title: item.lawTitle,
          lawNum: group.title,
          downloaded: Boolean(downloaded),
        });
      }
    }
    return out;
  }, [q, lib.selectedSet, lib.laws]);

  const hits = useMemo<Hit[]>(() => {
    const norm = q.trim();
    if (!norm) return [];
    if (scope === 'set') return setHits.slice(0, 50);

    const tabHits: Hit[] = tabs
      .filter((t) => t.title.includes(norm))
      .map((t) => ({ kind: 'tab', lawId: t.lawId, title: t.title }));

    const downloadedHits: Hit[] =
      lawsQuery.data?.laws
        .filter(
          (l) =>
            !tabHits.some((h) => h.lawId === l.filename) &&
            (l.lawTitle.includes(norm) || l.lawNum.includes(norm)),
        )
        .map((l) => ({
          kind: 'downloaded',
          lawId: l.filename,
          title: l.lawTitle,
          lawNum: l.lawNum,
        })) ?? [];

    const downloadedFilenames = new Set([
      ...tabHits.map((h) => h.lawId),
      ...downloadedHits.map((h) => h.lawId),
    ]);

    const remoteHits: Hit[] =
      remoteQuery.data?.laws
        .filter((r) => !downloadedFilenames.has(r.law_info.law_id))
        .slice(0, 20)
        .map((r) => ({
          kind: 'remote',
          lawId: r.law_info.law_id,
          title: r.revision_info.law_title,
          lawNum: r.law_info.law_num,
          enforcementDate: r.revision_info.amendment_enforcement_date,
        })) ?? [];

    return [...tabHits, ...downloadedHits, ...remoteHits];
  }, [q, scope, setHits, tabs, lawsQuery.data, remoteQuery.data]);

  useEffect(() => {
    setActive((i) => Math.min(i, Math.max(0, hits.length - 1)));
  }, [hits]);

  function pick(hit: Hit) {
    if (hit.kind === 'set') {
      void opener
        .openInSet(
          hit.title,
          hit.setLawId,
          (lib.selectedSet?.readOnly ?? false) || hit.autoLatest === true,
        )
        .then(() => onClose())
        .catch((e) => alert(String(e)));
      return;
    }
    if (hit.kind === 'tab' || hit.kind === 'downloaded') {
      if (!hit.lawId) return;
      void navigate({
        to: '/law/$lawId',
        params: { lawId: hit.lawId },
        search: { auto: undefined },
      });
      onClose();
      return;
    }
    if (onRemoteHit) {
      if (!hit.lawId) return;
      onRemoteHit(hit.lawId, hit.title);
      onClose();
      return;
    }
    if (!hit.lawId) return;
    void (async () => {
      const r = await downloadLaw(hit.lawId!);
      void navigate({
        to: '/law/$lawId',
        params: { lawId: r.lawId },
        search: { auto: undefined },
      });
      onClose();
    })();
  }

  function openTemporarily(hit: Hit) {
    if (hit.kind !== 'remote' || !hit.lawId) return;
    void opener
      .openTemporary(hit.title, hit.lawId)
      .then(() => onClose())
      .catch((e) => alert(String(e)));
  }

  function onKeyDown(e: React.KeyboardEvent) {
    if (e.key === 'Escape') {
      e.preventDefault();
      onClose();
      return;
    }
    if (e.key === 'ArrowDown') {
      e.preventDefault();
      setActive((i) => Math.min(hits.length - 1, i + 1));
      return;
    }
    if (e.key === 'ArrowUp') {
      e.preventDefault();
      setActive((i) => Math.max(0, i - 1));
      return;
    }
    if (e.key === 'Enter') {
      e.preventDefault();
      const h = hits[active];
      if (h) pick(h);
    }
  }

  return (
    <Modal
      open={open}
      onClose={onClose}
      labelledBy="global-search-title"
      testId="global-search-modal"
      className="max-w-xl"
    >
      <div className="dialog-header">
        <h2 id="global-search-title" className="text-base font-bold text-ink">法令名検索</h2>
        <button type="button" onClick={onClose} className="icon-btn ml-auto" aria-label="閉じる">
          <Icon name="close" size={18} />
        </button>
      </div>

      <div className="flex flex-wrap items-center gap-1 border-b border-border px-3 pt-2">
        <button
          type="button"
          onClick={() => { setScope('set'); setActive(0); }}
          className={`rounded-t-md px-3 py-1.5 text-sm ${scope === 'set' ? 'bg-accent-soft font-semibold text-accent-strong' : 'text-muted hover:text-ink'}`}
          data-testid="search-scope-set"
        >
          {lib.selectedSet?.name ?? '六法セット'}内
        </button>
        <button
          type="button"
          onClick={() => { setScope('all'); setActive(0); }}
          className={`rounded-t-md px-3 py-1.5 text-sm ${scope === 'all' ? 'bg-accent-soft font-semibold text-accent-strong' : 'text-muted hover:text-ink'}`}
          data-testid="search-scope-all"
        >
          e-Gov全体
        </button>
      </div>

      <div className="border-b border-border p-3">
        <label htmlFor="global-search-input" className="sr-only">法令名</label>
        <input
          id="global-search-input"
          ref={inputRef}
          type="search"
          value={q}
          onChange={(e) => setQ(e.target.value)}
          onKeyDown={onKeyDown}
          placeholder={scope === 'set' ? '現在の六法セット内を検索' : 'タブ / 既ダウンロード / e-Gov から検索'}
          className="input"
          data-testid="global-search-input"
        />
      </div>

      <ul className="min-h-0 flex-1 overflow-y-auto divide-y divide-border" data-testid="global-search-results">
        {hits.length === 0 && q.trim() && (
          <li className="px-4 py-4 text-sm text-muted">
            {scope === 'set' ? (
              <span>
                現在のセットに「{q.trim()}」はありません。
                <button type="button" onClick={() => setScope('all')} className="ml-1 underline">e-Gov全体を検索</button>
              </span>
            ) : remoteQuery.isFetching ? '検索中…' : '一致する法令がありません'}
          </li>
        )}
        {hits.map((h, i) => (
          <li key={`${h.kind}:${h.lawId ?? h.title}`} className={h.kind === 'remote' ? 'flex items-stretch' : undefined}>
            <button
              type="button"
              onMouseEnter={() => setActive(i)}
              onClick={() => pick(h)}
              className={`flex min-w-0 flex-1 items-baseline justify-between gap-3 px-4 py-3 text-left ${
                i === active ? 'bg-accent-soft' : 'hover:bg-surface-muted'
              }`}
              data-testid={`hit-${h.kind}`}
            >
              <span className="min-w-0">
                <span className="flex flex-wrap items-baseline gap-2">
                  <span className="badge badge-muted">
                    {h.kind === 'set' && 'セット'}
                    {h.kind === 'tab' && 'タブ'}
                    {h.kind === 'downloaded' && '既DL'}
                    {h.kind === 'remote' && 'e-Gov'}
                  </span>
                  <span className="truncate font-semibold text-ink">{h.title}</span>
                  {h.kind === 'set' && (
                    <span className="text-xs text-muted">{h.downloaded ? '取得済み' : '未取得'}</span>
                  )}
                </span>
                {h.lawNum && (
                  <span className="mt-1 block text-sm text-muted">
                    {h.lawNum}
                    {h.enforcementDate && ` (${h.enforcementDate} 施行)`}
                  </span>
                )}
              </span>
            </button>
            {h.kind === 'remote' && (
              <button
                type="button"
                onClick={() => openTemporarily(h)}
                className="shrink-0 px-3 text-xs text-muted hover:bg-surface-muted hover:text-ink"
                data-testid="hit-remote-temporary"
                title="ライブラリに追加せず、タブで開く"
              >
                タブで開くだけ
              </button>
            )}
          </li>
        ))}
      </ul>

      <div className="flex flex-wrap gap-3 border-t border-border px-4 py-2 text-sm text-muted">
        <span>↑↓ 選択</span>
        <span>Enter 決定</span>
        <span>Esc 閉じる</span>
      </div>
    </Modal>
  );
}
