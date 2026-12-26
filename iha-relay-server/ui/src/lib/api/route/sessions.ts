import { createApiClient, type ApiModule } from '#lib/api/client.ts';

const sessionsClient = createApiClient('/api/v1/sessions');

export interface SessionSummaryDto {
  id: string;
  isCurrent: boolean;
  createdAt: string;
  expiresAt: string;
  userAgent: string | null;
}

export interface SessionsListResponse {
  currentSessionId: string;
  sessions: SessionSummaryDto[];
}

export interface RevokeOtherSessionsResponse {
  revokedCount: number;
}

export const sessionsApi = {
  basePath: sessionsClient.basePath,
  list: () => sessionsClient.request<SessionsListResponse>(),
  revoke: (sessionId: string) =>
    sessionsClient.request<void>(`/${encodeURIComponent(sessionId)}`, {
      method: 'DELETE'
    }),
  revokeOthers: () =>
    sessionsClient.request<RevokeOtherSessionsResponse>('/others', {
      method: 'DELETE'
    })
} satisfies ApiModule<'/api/v1/sessions'>;
