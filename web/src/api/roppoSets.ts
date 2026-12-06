import { BUILTIN_SETS, activeRoppoEdition, type RoppoSetDefinition } from '@elaws/shared/roppoSets';
import { apiDelete, apiGet, apiPost, apiPut } from './client.js';

export interface RoppoItem {
  uuid: string;
  lawTitle: string;
  lawId?: string;
  autoLatest?: boolean;
  order: number;
}

export interface RoppoGroup {
  uuid: string;
  title: string;
  order: number;
  items: RoppoItem[];
}

export interface RoppoSet {
  uuid: string;
  slug: string;
  name: string;
  builtin: boolean;
  readOnly: boolean;
  order: number;
  groups: RoppoGroup[];
  createdAt: string;
  updatedAt: string;
}

export interface RoppoSetInput {
  name: string;
  groups: Array<{
    title: string;
    items: Array<{ lawTitle: string; lawId?: string | null; autoLatest?: boolean }>;
  }>;
}

export function fetchRoppoSets(): Promise<{ count: number; sets: RoppoSet[] }> {
  return apiGet('/api/roppo-sets');
}

/** Upsert the official built-in lists. Safe to call on every startup. */
export async function ensureBuiltinRoppoSets(): Promise<{ count: number; sets: RoppoSet[] }> {
  const edition = activeRoppoEdition();
  const sets = BUILTIN_SETS.map((def: RoppoSetDefinition, order) => ({
    slug: def.id,
    name: `${def.name}（${edition.label}）`,
    order,
    groups: def.categories.map((category) => ({
      title: category.title,
      items: category.laws.map((lawTitle) => ({ lawTitle })),
    })),
  }));
  return apiPost('/api/roppo-sets/ensure', { sets });
}

export function createRoppoSet(name: string): Promise<{ set: RoppoSet }> {
  return apiPost('/api/roppo-sets', { name });
}

export function replaceRoppoSet(uuid: string, input: RoppoSetInput): Promise<{ set: RoppoSet }> {
  return apiPut(`/api/roppo-sets/${encodeURIComponent(uuid)}`, input);
}

export function deleteRoppoSet(uuid: string): Promise<void> {
  return apiDelete(`/api/roppo-sets/${encodeURIComponent(uuid)}`);
}
