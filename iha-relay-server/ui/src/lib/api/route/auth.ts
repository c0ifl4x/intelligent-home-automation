import { createApiClient, type ApiModule } from '#lib/api/client.ts';

export interface SessionUserDto {
  id: number;
  username: string;
  isActive: boolean;
  permissionsMask: number;
  isSystemAccount: boolean;
}

interface CurrentUserResponse {
  authenticated: boolean;
  user: SessionUserDto | null;
  permissions: string[];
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

const authClient = createApiClient('/api/v1/auth');

export const authApi = {
  basePath: authClient.basePath,
  login: (username: string, password: string) =>
    authClient.request<LoginResponse>('/login', {
      method: 'POST',
      json: { username, password }
    }),
  logout: () =>
    authClient.request<void>('/logout', {
      method: 'DELETE',
      ignoreStatuses: [401, 404]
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
