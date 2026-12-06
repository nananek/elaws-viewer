import { useEffect, useMemo, useState } from 'react';
import { useNavigate } from '@tanstack/react-router';
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import {
  computeRevisionStatus,
  REVISION_STATUS_LABEL,
  revisionStatusFromEgov,
  type RevisionStatus,
} from '@elaws/shared/revision';
import { downloadLaw, fetchLawRevisions } from '../api/laws.js';
import { useRoppoLibrary } from '../state/roppo.js';
import { Icon } from './Icon.js';
import { Modal } from './Modal.js';

interface Props {
  open: boolean;
  /** Base law id, or a revision id whose prefix is the base law id. */
  lawId: string;
  lawTitle: string;
  lawNum?: string;
  /** Revision currently displayed in the viewer. */
  currentRevisionId?: string | null;
  /** Revision pinned to the set item. */
  pinnedRevisionId?: string | null;
  /** The set item is configured to follow e-Gov's current revision. */
  autoLatest?: boolean;
  canSetAutoLatest?: boolean;
  onAutoLatest?: () => void | Promise<void>;
  onSelectRevision?: (revisionId: string) => void | Promise<void>;
  onClose: () => void;
}

function revisionStatus(
  revisionId: string,
  egovStatus: string | null | undefined,
  allRevisionIds: string[],
): RevisionStatus {
  return (
    revisionStatusFromEgov(egovStatus) ??
    computeRevisionStatus(revisionId, allRevisionIds)
  );
}

/**
 * 改正履歴と版管理。
 *
 * e-Gov の `/law_revisions` を使い、現行・過去・未施行の版を一覧する。
 * 法令ビューアからは表示用、セットの項目からは版の選択・自動最新の設定に使う。
 */
export function LawRevisionsModal({
  open,
  lawId,
  lawTitle,
  lawNum = '',
  currentRevisionId = null,
  pinnedRevisionId = null,
  autoLatest = false,
  canSetAutoLatest = false,
  onAutoLatest,
  onSelectRevision,
  onClose,
}: Props) {
  const lib = useRoppoLibrary();
  const queryClient = useQueryClient();
  const navigate = useNavigate();
  const [error, setError] = useState<string | null>(null);

  const baseLawId = lawId.split('_')[0] || lawId;
  const revisionsQuery = useQuery({
    queryKey: ['lawRevisions', baseLawId],
    queryFn: () => fetchLawRevisions(baseLawId),
    enabled: open,
    staleTime: 60_000,
  });

  useEffect(() => {
    if (open) setError(null);
  }, [open]);

  const revisions = revisionsQuery.data?.laws ?? [];
  const allRevisionIds = useMemo(
    () => revisions.map((r) => r.revision_info.law_revision_id),
    [revisions],
  );

  const downloadMutation = useMutation({
    // Opening a specific revision from the history pins it to that revision.
    mutationFn: (revisionId: string) => downloadLaw(baseLawId, revisionId, false, false),
  });

  function openRevision(filename: string) {
    void navigate({
      to: '/law/$lawId',
      params: { lawId: filename },
      search: { auto: undefined },
    });
    onClose();
  }

  async function chooseRevision(revisionId: string, downloadedFilename?: string) {
    setError(null);
    try {
      await onSelectRevision?.(revisionId);
      if (downloadedFilename) {
        openRevision(downloadedFilename);
        return;
      }
      const result = await downloadMutation.mutateAsync(revisionId);
      await queryClient.invalidateQueries({ queryKey: ['laws'] });
      void navigate({
        to: '/law/$lawId',
        params: { lawId: result.lawId },
        search: { auto: undefined },
      });
      onClose();
    } catch (e) {
      setError(String(e));
    }
  }

  async function chooseAutoLatest() {
    if (!onAutoLatest) return;
    setError(null);
    try {
      await onAutoLatest();
      onClose();
    } catch (e) {
      setError(String(e));
    }
  }

  return (
    <Modal
      open={open}
      onClose={onClose}
      labelledBy="law-revisions-title"
      testId="law-revisions-modal"
      className="max-w-2xl"
    >
      <div className="dialog-header">
        <div className="min-w-0">
          <h2 id="law-revisions-title" className="text-base font-bold text-ink">
            改正履歴
          </h2>
          <p className="truncate text-sm text-muted">
            {lawTitle}{lawNum ? ` · ${lawNum}` : ''}
          </p>
        </div>
        <button type="button" onClick={onClose} className="icon-btn ml-auto" aria-label="閉じる">
          <Icon name="close" size={18} />
        </button>
      </div>

      {error && (
        <div className="mx-4 mt-3 rounded-md border border-[#e3bdb8] bg-danger-soft px-3 py-2 text-sm text-danger" role="alert">
          {error}
        </div>
      )}

      {(canSetAutoLatest || autoLatest) && (
        <div className="flex flex-wrap items-center gap-3 border-b border-border px-4 py-3" data-testid="law-revision-auto">
          <div className="min-w-0 flex-1">
            <div className="flex flex-wrap items-center gap-2">
              <span className="text-sm font-semibold text-ink">自動最新</span>
              {autoLatest && <span className="badge badge-accent">設定中</span>}
            </div>
            <p className="text-sm text-muted">e-Gov の現行版を開きます</p>
          </div>
          <button
            type="button"
            onClick={() => void chooseAutoLatest()}
            disabled={!onAutoLatest || downloadMutation.isPending}
            className={autoLatest ? 'btn btn-ghost btn-sm' : 'btn btn-primary btn-sm'}
          >
            {autoLatest ? '現行版を開く' : 'この設定にする'}
          </button>
        </div>
      )}

      <div className="min-h-0 flex-1 overflow-y-auto" data-testid="law-revisions-list">
        {revisionsQuery.isFetching && (
          <p className="px-4 py-5 text-sm text-muted">改正履歴を読み込み中…</p>
        )}
        {revisionsQuery.error && (
          <p className="px-4 py-5 text-sm text-danger">
            {String(revisionsQuery.error)}
          </p>
        )}
        {!revisionsQuery.isFetching && !revisionsQuery.error && revisions.length === 0 && (
          <p className="px-4 py-5 text-sm text-muted">改正履歴がありません。</p>
        )}
        <ul className="divide-y divide-border">
          {revisions.map((r) => {
            const revisionId = r.revision_info.law_revision_id;
            const status = revisionStatus(
              revisionId,
              r.revision_info.current_revision_status,
              allRevisionIds,
            );
            const downloaded = lib.laws.find((law) => law.filename === revisionId);
            const isOpen = revisionId === currentRevisionId;
            const isPinned = revisionId === pinnedRevisionId;
            const busy = downloadMutation.isPending &&
              downloadMutation.variables === revisionId;
            return (
              <li
                key={revisionId}
                className="flex flex-wrap items-center gap-3 px-4 py-3"
                data-testid="law-revision-row"
              >
                <div className="min-w-0 flex-1">
                  <div className="flex flex-wrap items-center gap-2">
                    <span className="text-sm font-semibold text-ink">
                      {r.revision_info.amendment_enforcement_date ?? '施行日不明'}
                    </span>
                    <span className={`badge ${
                      status === 'current'
                        ? 'badge-accent'
                        : status === 'past'
                          ? 'badge-muted'
                          : 'badge-warning'
                    }`}>
                      {REVISION_STATUS_LABEL[status]}
                    </span>
                    {isOpen && <span className="badge badge-accent">表示中</span>}
                    {isPinned && !autoLatest && <span className="badge badge-accent">設定中</span>}
                    {downloaded && !isOpen && !isPinned && <span className="badge badge-muted">取得済み</span>}
                  </div>
                  <div className="mt-0.5 truncate font-mono text-xs text-muted">
                    {revisionId}
                  </div>
                </div>
                <button
                  type="button"
                  onClick={() => void chooseRevision(revisionId, downloaded?.filename)}
                  disabled={isOpen || downloadMutation.isPending}
                  className={downloaded ? 'btn btn-ghost btn-sm' : 'btn btn-primary btn-sm'}
                >
                  {isOpen ? '表示中' : busy ? '取得中…' : downloaded ? '開く' : '取得して開く'}
                </button>
              </li>
            );
          })}
        </ul>
      </div>
    </Modal>
  );
}
