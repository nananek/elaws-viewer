import { useEffect, useMemo, useState } from 'react';
import { useNavigate } from '@tanstack/react-router';
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import type { LawBody } from '@elaws/shared/types';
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
  body: LawBody;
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
 * 取得済みの版はそのまま開き、未取得の版はダウンロードしてから開く。
 */
export function LawRevisionsModal({ open, body, onClose }: Props) {
  const lib = useRoppoLibrary();
  const queryClient = useQueryClient();
  const navigate = useNavigate();
  const [error, setError] = useState<string | null>(null);

  // body.lawId is a revision id such as `129..._20260624_...`. The revision
  // list endpoint expects the base law id.
  const lawId = body.lawId.split('_')[0] || body.lawId;

  const revisionsQuery = useQuery({
    queryKey: ['lawRevisions', lawId],
    queryFn: () => fetchLawRevisions(lawId),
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
    mutationFn: (revisionId: string) => downloadLaw(lawId, revisionId),
    onSuccess: (r) => {
      void queryClient.invalidateQueries({ queryKey: ['laws'] });
      void navigate({ to: '/law/$lawId', params: { lawId: r.lawId } });
      onClose();
    },
    onError: (e) => setError(String(e)),
  });

  function openRevision(filename: string) {
    void navigate({ to: '/law/$lawId', params: { lawId: filename } });
    onClose();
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
            {body.lawTitle} · {body.lawNum}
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
            const isOpen = revisionId === body.lawId;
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
                    {downloaded && !isOpen && <span className="badge badge-muted">取得済み</span>}
                  </div>
                  <div className="mt-0.5 truncate font-mono text-xs text-muted">
                    {revisionId}
                  </div>
                </div>
                {downloaded ? (
                  <button
                    type="button"
                    onClick={() => openRevision(downloaded.filename)}
                    disabled={isOpen}
                    className="btn btn-ghost btn-sm"
                  >
                    {isOpen ? '表示中' : '開く'}
                  </button>
                ) : (
                  <button
                    type="button"
                    onClick={() => downloadMutation.mutate(revisionId)}
                    disabled={downloadMutation.isPending}
                    className="btn btn-primary btn-sm"
                  >
                    {busy ? '取得中…' : '取得して開く'}
                  </button>
                )}
              </li>
            );
          })}
        </ul>
      </div>
    </Modal>
  );
}
