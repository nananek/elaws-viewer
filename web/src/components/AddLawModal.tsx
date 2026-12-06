import { useEffect, useMemo, useRef, useState } from 'react';
import { useNavigate } from '@tanstack/react-router';
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import {
  type EgovSearchResponse,
  downloadLaw,
  fetchLawRevisions,
  fetchLaws,
  searchLawsRemote,
} from '../api/laws.js';
import { REVISION_STATUS_LABEL, revisionStatusFromEgov } from '@elaws/shared/revision';
import { Icon } from './Icon.js';
import { Modal } from './Modal.js';

interface Props {
  open: boolean;
  onClose: () => void;
  /** Pre-fill the title search box (used when handing off from `/` search). */
  initialQuery?: string;
}

type Hit = EgovSearchResponse['laws'][number];

/** YYYYMMDD or YYYY-MM-DD → Date for comparison. Returns null when blank. */
function parseEnforcementDate(d: string | null): Date | null {
  if (!d) return null;
  const norm = d.replace(/-/g, '');
  if (!/^\d{8}$/.test(norm)) return null;
  const y = parseInt(norm.slice(0, 4), 10);
  const m = parseInt(norm.slice(4, 6), 10);
  const day = parseInt(norm.slice(6, 8), 10);
  return new Date(Date.UTC(y, m - 1, day));
}

/** Choose default revision: latest with `amendment_enforcement_date <= today`. */
function pickDefaultRevision(hits: Hit[]): Hit | null {
  const today = new Date();
  const eligible = hits.filter((h) => {
    const d = parseEnforcementDate(h.revision_info.amendment_enforcement_date);
    return d !== null && d <= today;
  });
  if (eligible.length === 0) return hits[0] ?? null;
  eligible.sort((a, b) =>
    b.revision_info.law_revision_id.localeCompare(a.revision_info.law_revision_id),
  );
  return eligible[0]!;
}

export function AddLawModal({ open, onClose, initialQuery = '' }: Props) {
  const [q, setQ] = useState(initialQuery);
  const [debouncedQ, setDebouncedQ] = useState(initialQuery);
  const [revisionsFor, setRevisionsFor] = useState<Hit | null>(null);
  const inputRef = useRef<HTMLInputElement>(null);
  const navigate = useNavigate();
  const queryClient = useQueryClient();

  useEffect(() => {
    if (open) {
      setQ(initialQuery);
      setDebouncedQ(initialQuery);
      setRevisionsFor(null);
    }
  }, [open, initialQuery]);

  useEffect(() => {
    const t = window.setTimeout(() => setDebouncedQ(q.trim()), 300);
    return () => window.clearTimeout(t);
  }, [q]);

  useEffect(() => {
    if (!open) return;
    const t = window.setTimeout(() => inputRef.current?.focus(), 0);
    return () => window.clearTimeout(t);
  }, [open]);

  const searchQuery = useQuery({
    queryKey: ['laws', 'search', debouncedQ],
    queryFn: () => searchLawsRemote(debouncedQ),
    enabled: open && debouncedQ.length >= 2,
    staleTime: 30_000,
  });

  const revisionsKey = revisionsFor
    ? revisionsFor.law_info.law_num || revisionsFor.law_info.law_id
    : '';
  const revisionsQuery = useQuery({
    queryKey: ['laws', 'revisions', revisionsKey],
    queryFn: () => fetchLawRevisions(revisionsKey),
    enabled: open && revisionsKey !== '',
    staleTime: 30_000,
  });
  const lawsQuery = useQuery({
    queryKey: ['laws'],
    queryFn: fetchLaws,
    enabled: open && !!revisionsFor,
    staleTime: 30_000,
  });

  const downloadMutation = useMutation({
    mutationFn: ({
      lawId,
      revisionId,
      autoLatest,
    }: {
      lawId: string;
      revisionId?: string;
      autoLatest: boolean;
    }) => downloadLaw(lawId, revisionId, false, autoLatest),
    onSuccess: (r, variables) => {
      void queryClient.invalidateQueries({ queryKey: ['laws'] });
      void navigate({
        to: '/law/$lawId',
        params: { lawId: r.lawId },
        search: { auto: variables.autoLatest ? true : undefined },
      });
      onClose();
    },
  });

  const hits = searchQuery.data?.laws ?? [];
  const revisionHits = revisionsQuery.data?.laws ?? [];
  const defaultRevision = useMemo(
    () => pickDefaultRevision(revisionHits),
    [revisionHits],
  );

  function downloadHit(h: Hit, revisionId: string | undefined, autoLatest: boolean) {
    downloadMutation.mutate({ lawId: h.law_info.law_id, revisionId, autoLatest });
  }

  function openDownloaded(filename: string) {
    const downloaded = lawsQuery.data?.laws.find((law) => law.filename === filename);
    void navigate({
      to: '/law/$lawId',
      params: { lawId: filename },
      search: { auto: downloaded?.autoLatest ? true : undefined },
    });
    onClose();
  }

  return (
    <Modal
      open={open}
      onClose={onClose}
      labelledBy="add-law-title"
      testId="add-law-modal"
      className="max-w-2xl"
    >
      <div className="dialog-header">
        <div className="min-w-0">
          <h2 id="add-law-title" className="text-base font-bold text-ink">法令を追加</h2>
          <p className="text-sm text-muted">現行版・過去版・未施行版を選んで追加できます</p>
        </div>
        <button type="button" onClick={onClose} className="icon-btn ml-auto" aria-label="閉じる">
          <Icon name="close" size={18} />
        </button>
      </div>

      <div className="border-b border-border p-4">
        <label htmlFor="add-law-search" className="label">法令名</label>
        <input
          id="add-law-search"
          ref={inputRef}
          type="search"
          value={q}
          onChange={(e) => setQ(e.target.value)}
          placeholder="例: 民法 / 会社法 / 個人情報"
          className="input"
          data-testid="add-law-search-input"
        />
      </div>

      {downloadMutation.isPending && (
        <p className="px-4 py-2 text-sm text-muted" role="status">ダウンロード中…</p>
      )}

      {downloadMutation.error && (
        <div className="mx-4 mt-3 rounded-md border border-[#e3bdb8] bg-danger-soft px-3 py-2 text-sm text-danger" role="alert">
          {String(downloadMutation.error)}
        </div>
      )}

      <div className="min-h-0 flex-1 overflow-y-auto" data-testid="add-law-results">
        {!revisionsFor && (
          <ul className="divide-y divide-border">
            {searchQuery.isFetching && (
              <li className="px-4 py-4 text-sm text-muted">検索中…</li>
            )}
            {!searchQuery.isFetching && hits.length === 0 && debouncedQ && (
              <li className="px-4 py-4 text-sm text-muted">一致する法令がありません</li>
            )}
            {!debouncedQ && (
              <li className="px-4 py-4 text-sm text-muted">法令名を2文字以上入力してください</li>
            )}
            {hits.map((h) => (
              <li
                key={h.revision_info.law_revision_id}
                className="flex flex-wrap items-center gap-3 px-4 py-3"
                data-testid="add-law-hit"
              >
                <div className="min-w-0 flex-1">
                  <div className="font-semibold text-ink">{h.revision_info.law_title}</div>
                  <div className="text-sm text-muted">
                    {h.law_info.law_num}
                    {h.revision_info.amendment_enforcement_date && (
                      <> · {h.revision_info.amendment_enforcement_date} 施行</>
                    )}
                  </div>
                </div>
                <button
                  type="button"
                  onClick={() => setRevisionsFor(h)}
                  className="btn btn-ghost btn-sm"
                  data-testid="add-law-other-revisions"
                >
                  改正履歴を見る
                </button>
                <button
                  type="button"
                  onClick={() => downloadHit(h, undefined, true)}
                  disabled={downloadMutation.isPending}
                  className="btn btn-primary btn-sm"
                  data-testid="add-law-add-current"
                  title="e-Gov の現行版を取得し、自動最新に設定"
                >
                  自動最新で追加
                </button>
              </li>
            ))}
          </ul>
        )}

        {revisionsFor && (
          <div>
            <div className="flex flex-wrap items-center gap-2 border-b border-border px-4 py-3">
              <span className="min-w-0 flex-1 truncate font-semibold text-ink">
                {revisionsFor.revision_info.law_title}
              </span>
              <span className="text-sm text-muted">{revisionsFor.law_info.law_num}</span>
              <button
                type="button"
                onClick={() => setRevisionsFor(null)}
                className="btn btn-ghost btn-sm"
              >
                ← 検索結果に戻る
              </button>
            </div>
            <p className="px-4 py-2 text-sm text-muted">
              改正履歴から選ぶと、その版に固定して追加します。
            </p>
            {revisionsQuery.isFetching && (
              <p className="px-4 py-3 text-sm text-muted">改正版を読み込み中…</p>
            )}
            <ul className="divide-y divide-border">
              {revisionHits.map((r) => {
                const isDefault =
                  defaultRevision?.revision_info.law_revision_id ===
                  r.revision_info.law_revision_id;
                const status = revisionStatusFromEgov(
                  r.revision_info.current_revision_status,
                );
                const downloaded = (lawsQuery.data?.laws ?? []).find(
                  (law) => law.filename === r.revision_info.law_revision_id,
                );
                return (
                  <li
                    key={r.revision_info.law_revision_id}
                    className="flex flex-wrap items-center gap-3 px-4 py-3"
                    data-testid="add-law-revision"
                  >
                    <div className="min-w-0 flex-1">
                      <div className="flex flex-wrap items-center gap-2">
                        <span className="text-sm font-semibold text-ink">
                          {r.revision_info.amendment_enforcement_date ?? '施行日不明'}
                        </span>
                        {status && (
                          <span className={`badge ${
                            status === 'current'
                              ? 'badge-accent'
                              : status === 'past'
                                ? 'badge-muted'
                                : 'badge-warning'
                          }`}>
                            {REVISION_STATUS_LABEL[status]}
                          </span>
                        )}
                        {isDefault && <span className="badge badge-accent">既定</span>}
                        {downloaded && <span className="badge badge-muted">取得済み</span>}
                      </div>
                      <div className="mt-0.5 truncate font-mono text-xs text-muted">
                        {r.revision_info.law_revision_id}
                      </div>
                    </div>
                    <button
                      type="button"
                      onClick={() =>
                        downloaded
                          ? openDownloaded(downloaded.filename)
                          : downloadHit(r, r.revision_info.law_revision_id, false)
                      }
                      disabled={downloadMutation.isPending}
                      className={downloaded ? 'btn btn-ghost btn-sm' : 'btn btn-primary btn-sm'}
                    >
                      {downloaded ? '開く' : 'この版で固定して追加'}
                    </button>
                  </li>
                );
              })}
            </ul>
          </div>
        )}
      </div>
    </Modal>
  );
}
