import type { DownloadedLaw, LawBody } from '@elaws/shared/types';
import { apiDelete, apiGet, apiPost } from './client.js';

export interface LawsListResponse {
  count: number;
  laws: DownloadedLaw[];
}

export function fetchLaws(): Promise<LawsListResponse> {
  return apiGet<LawsListResponse>('/api/laws');
}

export function fetchLawBody(lawId: string): Promise<LawBody> {
  return apiGet<LawBody>(`/api/laws/${encodeURIComponent(lawId)}/body`);
}

export interface DownloadResponse {
  lawId: string;
  lawNum: string;
  lawTitle: string;
  nodes: number;
  uuid: string;
  temporary?: boolean;
}

export function downloadLaw(
  lawId: string,
  revisionId?: string,
  temporary = false,
  autoLatest?: boolean,
): Promise<DownloadResponse> {
  const params = new URLSearchParams();
  if (revisionId) params.set('revisionId', revisionId);
  if (temporary) params.set('temporary', '1');
  if (autoLatest !== undefined) params.set('autoLatest', autoLatest ? '1' : '0');
  const qs = params.toString() ? `?${params.toString()}` : '';
  return apiPost<DownloadResponse>(
    `/api/laws/${encodeURIComponent(lawId)}/download${qs}`,
  );
}

/** Cache a law body and open it without adding it to the library. */
export function openLawTemporarily(
  lawId: string,
  revisionId?: string,
): Promise<DownloadResponse> {
  return downloadLaw(lawId, revisionId, true);
}

export function deleteLaw(lawId: string): Promise<void> {
  return apiDelete(`/api/laws/${encodeURIComponent(lawId)}`);
}

export interface EgovSearchResponse {
  total_count: number;
  count: number;
  next_offset: number;
  laws: Array<{
    law_info: { law_id: string; law_num: string };
    revision_info: {
      law_title: string;
      law_revision_id: string;
      amendment_enforcement_date: string | null;
      current_revision_status?: string | null;
    };
  }>;
}

export function searchLawsRemote(q: string): Promise<EgovSearchResponse> {
  return apiGet<EgovSearchResponse>(`/api/laws/search?q=${encodeURIComponent(q)}`);
}

export function fetchLawRevisions(
  lawNumOrId: string,
): Promise<EgovSearchResponse> {
  return apiGet<EgovSearchResponse>(
    `/api/law-revisions/${encodeURIComponent(lawNumOrId)}`,
  );
}
