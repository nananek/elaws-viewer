import { useEffect, useMemo, useRef, useState } from 'react';
import { useNavigate } from '@tanstack/react-router';
import { useQuery } from '@tanstack/react-query';
import { downloadLaw, fetchLaws, searchLawsRemote } from '../api/laws.js';
import { useTabs } from '../state/tabs.js';
import { Icon } from './Icon.js';
import { Modal } from './Modal.js';

interface Props {
  open: boolean;
  onClose: () => void;
  /** Optional override for "remote hit clicked" — used by AddLawModal. */
  onRemoteHit?: (lawId: string, lawTitle: string) => void;
}

interface Hit {
  kind: 'tab' | 'downloaded' | 'remote';
  lawId: string;
  title: string;
  lawNum?: string;
  enforcementDate?: string | null;
}

export function GlobalLawSearchModal({ open, onClose, onRemoteHit }: Props) {
  const [q, setQ] = useState('');
  const [debouncedQ, setDebouncedQ] = useState('');
  const [active, setActive] = useState(0);
  const navigate = useNavigate();
  const inputRef = useRef<HTMLInputElement>(null);
  const tabs = useTabs((s) => s.tabs);

  useEffect(() => {
    if (!open) {
      setQ('');
      setDebouncedQ('');
      setActive(0);
      return;
    }
    const t = window.setTimeout(() => inputRef.current?.focus(), 0);
    return () => window.clearTimeout(t);
  }, [open]);

  useEffect(() => {
    const t = window.setTimeout(() => setDebouncedQ(q.trim()), 300);
    return () => window.clearTimeout(t);
  }, [q]);

  const lawsQuery = useQuery({ queryKey: ['laws'], queryFn: fetchLaws, enabled: open });

  const remoteQuery = useQuery({
    queryKey: ['laws', 'search', debouncedQ],
    queryFn: () => searchLawsRemote(debouncedQ),
    enabled: open && debouncedQ.length >= 2,
    staleTime: 30_000,
  });

  const hits = useMemo<Hit[]>(() => {
    const norm = q.trim();
    if (!norm) return [];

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
  }, [q, tabs, lawsQuery.data, remoteQuery.data]);

  useEffect(() => {
    setActive((i) => Math.min(i, Math.max(0, hits.length - 1)));
  }, [hits]);

  function pick(hit: Hit) {
    if (hit.kind === 'tab' || hit.kind === 'downloaded') {
      void navigate({ to: '/law/$lawId', params: { lawId: hit.lawId } });
      onClose();
      return;
    }
    if (onRemoteHit) {
      onRemoteHit(hit.lawId, hit.title);
      onClose();
      return;
    }
    void (async () => {
      const r = await downloadLaw(hit.lawId);
      void navigate({ to: '/law/$lawId', params: { lawId: r.lawId } });
      onClose();
    })();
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

      <div className="border-b border-border p-3">
        <label htmlFor="global-search-input" className="sr-only">法令名</label>
        <input
          id="global-search-input"
          ref={inputRef}
          type="search"
          value={q}
          onChange={(e) => setQ(e.target.value)}
          onKeyDown={onKeyDown}
          placeholder="タブ / 既ダウンロード / e-Gov から検索"
          className="input"
          data-testid="global-search-input"
        />
      </div>

      <ul className="min-h-0 flex-1 overflow-y-auto divide-y divide-border" data-testid="global-search-results">
        {hits.length === 0 && q.trim() && (
          <li className="px-4 py-4 text-sm text-muted">
            {remoteQuery.isFetching ? '検索中…' : '一致する法令がありません'}
          </li>
        )}
        {hits.map((h, i) => (
          <li key={`${h.kind}:${h.lawId}`}>
            <button
              type="button"
              onMouseEnter={() => setActive(i)}
              onClick={() => pick(h)}
              className={`flex w-full items-baseline justify-between gap-3 px-4 py-3 text-left ${
                i === active ? 'bg-accent-soft' : 'hover:bg-surface-muted'
              }`}
              data-testid={`hit-${h.kind}`}
            >
              <span className="min-w-0">
                <span className="flex flex-wrap items-baseline gap-2">
                  <span className="badge badge-muted">
                    {h.kind === 'tab' && 'タブ'}
                    {h.kind === 'downloaded' && '既DL'}
                    {h.kind === 'remote' && 'e-Gov'}
                  </span>
                  <span className="truncate font-semibold text-ink">{h.title}</span>
                </span>
                {h.lawNum && (
                  <span className="mt-1 block text-sm text-muted">
                    {h.lawNum}
                    {h.enforcementDate && ` (${h.enforcementDate} 施行)`}
                  </span>
                )}
              </span>
            </button>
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
