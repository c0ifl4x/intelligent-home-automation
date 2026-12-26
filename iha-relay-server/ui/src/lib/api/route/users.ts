import { createApiClient, type ApiModule } from '#lib/api/client.ts';

const userClient = createApiClient('/api/v1/users');

export interface PermissionSummaryDto {
  name: string;
  bitmask: string;
  bit: number;
  isAdmin: boolean;
  usersCount: number;
}

export interface UserSummaryDto {
  id: number;
  username: string;
  isActive: boolean;
  permissionsMask: number;
  isSystemAccount: boolean;
}

export interface UsersListResponse {
  users: UserSummaryDto[];
  permissions: PermissionSummaryDto[];
}

export interface PermissionOptionDto {
  name: string;
  bitmask: string;
  bit: number;
  isAdmin: boolean;
  enabled: boolean;
}

export interface UserPrivilegesResponse {
  user: UserSummaryDto;
  permissions: PermissionOptionDto[];
}

export interface CreateUserRequest {
  username: string;
  isActive: boolean;
  privileges: string[];
}

export interface CreateUserResponse {
  id: number;
  username: string;
  isActive: boolean;
  permissionsMask: number;
  activationToken: string;
  activationUrl: string;
  activationExpiresAt: string;
}

export interface UpdateUserPrivilegesRequest {
  privileges: string[];
}

export interface UpdateAccountStateRequest {
  isActive: boolean;
}

export interface RevokePasswordResponse {
  userId: number;
  username: string;
  mustChangePassword: boolean;
  activationToken: string;
  activationUrl: string;
  activationExpiresAt: string;
}

export const usersApi = {
  basePath: userClient.basePath,
  list: () => userClient.request<UsersListResponse>(''),
  permissionOptions: () => userClient.request<PermissionOptionDto[]>('/permissions'),
  create: (payload: CreateUserRequest) =>
    userClient.request<CreateUserResponse>('', {
      method: 'POST',
      json: payload
    }),
  getPrivileges: (userId: number) => userClient.request<UserPrivilegesResponse>(`/${userId}/privileges`),
  updatePrivileges: (userId: number, payload: UpdateUserPrivilegesRequest) =>
    userClient.request<void>(`/${userId}/privileges`, {
      method: 'PUT',
      json: payload
    }),
  updateState: (userId: number, payload: UpdateAccountStateRequest) =>
    userClient.request<void>(`/${userId}/state`, {
      method: 'PATCH',
      json: payload
    }),
  remove: (userId: number) =>
    userClient.request<void>(`/${userId}`, {
      method: 'DELETE'
    }),
  revokePassword: (userId: number) =>
    userClient.request<RevokePasswordResponse>(`/${userId}/revoke-password`, {
      method: 'POST'
    })
} satisfies ApiModule<'/api/v1/users'>;
