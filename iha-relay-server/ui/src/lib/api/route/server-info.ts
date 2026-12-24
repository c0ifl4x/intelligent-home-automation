import { createApiClient, type ApiModule } from '#lib/api/client.ts';

export interface ServerInfoResponse {
  compilationHash: string;
  compilationLongHash: string;
  timestampMs: number;
}

const serverInfoClient = createApiClient('/api/v1/info');

export const serverInfoApi = {
  basePath: serverInfoClient.basePath,
  get: () => serverInfoClient.request<ServerInfoResponse>('/').catch(() => null)
} satisfies ApiModule<'/api/v1/info'>;
