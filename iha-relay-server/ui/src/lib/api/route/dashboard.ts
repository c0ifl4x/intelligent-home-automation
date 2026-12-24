import { createApiClient, type ApiModule } from '#lib/api/client.ts';

const dashboardClient = createApiClient('/api/v1/dashboard');

interface DashboardResponse {
  serverIp: string;
  mdnsServiceName: string;
}

export const dashboardApi = {
  basePath: dashboardClient.basePath,
  get: () => dashboardClient.request<DashboardResponse>()
} satisfies ApiModule<'/api/v1/dashboard'>;
