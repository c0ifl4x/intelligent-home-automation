import { usersApi, type UserPrivilegesResponse } from '#lib/api/route/users.ts';

export function parsePositiveUserId(rawId: string | undefined): number | null {
  if (!rawId) {
    return null;
  }
  const parsed = Number(rawId);
  return Number.isInteger(parsed) && parsed > 0 ? parsed : null;
}

export function extractEnabledPrivilegeNames(data: UserPrivilegesResponse): string[] {
  return data.permissions.filter((perm) => perm.enabled).map((perm) => perm.name);
}

export async function loadUserPrivileges(
  userId: number,
  onLoaded?: (selectedNames: string[]) => void
): Promise<UserPrivilegesResponse> {
  const data = await usersApi.getPrivileges(userId);
  onLoaded?.(extractEnabledPrivilegeNames(data));
  return data;
}

export interface SaveUserPrivilegesCallbacks {
  setSaving: (saving: boolean) => void;
  setNotice: (message: string | null) => void;
  setError: (message: string | null) => void;
  reload: () => Promise<unknown>;
}

export async function saveUserPrivileges(
  params: {
    userId: number;
    username: string;
    privileges: readonly string[];
    isSystemAccount: boolean;
    canWriteUsers: boolean;
  },
  callbacks: SaveUserPrivilegesCallbacks
): Promise<boolean> {
  const { userId, username, privileges, isSystemAccount, canWriteUsers } = params;
  if (isSystemAccount || !canWriteUsers) {
    return false;
  }
  callbacks.setError(null);
  callbacks.setNotice(null);
  callbacks.setSaving(true);
  try {
    await usersApi.updatePrivileges(userId, { privileges: [...privileges] });
    callbacks.setNotice(`Privileges updated for "${username}".`);
    await callbacks.reload();
    return true;
  } catch (err) {
    callbacks.setError(err instanceof Error ? err.message : 'Failed to update privileges.');
    return false;
  } finally {
    callbacks.setSaving(false);
  }
}
