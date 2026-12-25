import { apiDelete, apiGet, apiPost } from './client.js';

export interface ApiToken {
  id: string;
  name: string;
  prefix: string;
  createdAt: string;
  lastUsedAt: string | null;
  expiresAt: string | null;
}

export interface ApiTokenList {
  count: number;
  tokens: ApiToken[];
}

export interface CreateApiTokenPayload {
  name: string;
  expiresInDays?: number;
}

export interface CreateApiTokenResponse {
  token: string;
  apiToken: ApiToken;
}

export function fetchApiTokens(): Promise<ApiTokenList> {
  return apiGet<ApiTokenList>('/api/tokens');
}

export function createApiToken(
  payload: CreateApiTokenPayload,
): Promise<CreateApiTokenResponse> {
  return apiPost<CreateApiTokenResponse>('/api/tokens', payload);
}

export function deleteApiToken(id: string): Promise<void> {
  return apiDelete(`/api/tokens/${encodeURIComponent(id)}`);
}
