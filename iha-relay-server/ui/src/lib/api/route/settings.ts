import { createApiClient, type ApiModule } from '#lib/api/client.ts';

const settingsClient = createApiClient('/api/v1/settings');

export interface AccountSettingsDto {
  omitDefaultPasswordCheck: boolean;
}

// eslint-disable-next-line @typescript-eslint/no-empty-object-type
export interface SystemSettingsDto {}

export const settingsApi = {
  basePath: settingsClient.basePath,
  getAccount: () => settingsClient.request<AccountSettingsDto>('/account'),
  updateAccount: (payload: AccountSettingsDto) =>
    settingsClient.request<void>('/account', {
      method: 'POST',
      json: payload
    }),
  getSystem: () => settingsClient.request<SystemSettingsDto>('/system'),
  updateSystem: (payload: SystemSettingsDto) =>
    settingsClient.request<void>('/system', {
      method: 'POST',
      json: payload
    })
} satisfies ApiModule<'/api/v1/settings'>;
