import { createApiClient, type ApiModule } from '#lib/api/client.ts';

export interface SessionUserDto {
  id: number;
  username: string;
  isActive: boolean;
  permissionsMask: number;
  isSystemAccount: boolean;
}

export interface ResourceAccessDto {
  read?: boolean;
  write?: boolean;
}

export const permissionResourceKeys = ['env_status', 'doorbell', 'users', 'system_settings'] as const;

export type PermissionResourceKey = (typeof permissionResourceKeys)[number];
export type PermissionMatrix = Record<PermissionResourceKey, ResourceAccessDto>;

export interface CurrentUserResponse {
  authenticated: boolean;
  isAdmin: boolean;
  panelAccess?: boolean;
  user: SessionUserDto | null;
  permissions: string[];
  access: Partial<PermissionMatrix>;
  allowedPatterns: string[];
}

interface LoginResponse {
  headerName: string;
  sessionId: string;
  mustChangePassword: boolean;
}

interface PasswordPolicyStatusResponse {
  mustChangePassword: boolean;
}

interface ChangePasswordPayload {
  currentPassword: string;
  newPassword: string;
  repeatNewPassword: string;
}

export interface ActivateAccountPayload {
  token: string;
  newPassword: string;
  repeatNewPassword: string;
}

const authClient = createApiClient('/api/v1/auth');

export const authApi = {
  basePath: authClient.basePath,
  login: (username: string, password: string) =>
    authClient.request<LoginResponse>('/login', {
      method: 'POST',
      headers: {
        'x-client': 'RELAY_PANEL'
      },
      json: { username, password }
    }),
  logout: () =>
    authClient.request<void>('/logout', {
      method: 'DELETE',
      ignoreStatuses: [401, 404]
    }),
  activate: (payload: ActivateAccountPayload) =>
    authClient.request<LoginResponse>('/activate', {
      method: 'POST',
      json: payload
    }),
  me: () => authClient.request<CurrentUserResponse>('/me'),
  passwordStatus: () => authClient.request<PasswordPolicyStatusResponse>('/password/status'),
  changePassword: (payload: ChangePasswordPayload) =>
    authClient.request<void>('/password', {
      method: 'POST',
      json: payload
    }),
  keepDefaultPassword: (doNotCheck: boolean) =>
    authClient.request<void>('/password/keep', {
      method: 'POST',
      json: { doNotCheck }
    })
} satisfies ApiModule<'/api/v1/auth'>;
