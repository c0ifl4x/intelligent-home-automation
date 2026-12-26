import { usersApi, type RevokePasswordResponse, type UserSummaryDto } from '#lib/api/route/users.ts';

export interface UserActionCallbacks {
  setBusyUserId: (id: number | null) => void;
  setNotice: (message: string | null) => void;
  setError: (message: string | null) => void;
  reloadUsers: () => Promise<void>;
  onPasswordRevoked: (response: RevokePasswordResponse) => void;
}

export async function runUserAction<T>(
  userId: number,
  fallbackError: string,
  callbacks: Pick<UserActionCallbacks, 'setBusyUserId' | 'setNotice' | 'setError' | 'reloadUsers'>,
  action: () => Promise<{ result: T; notice: string; reloadList?: boolean }>
): Promise<T | null> {
  callbacks.setError(null);
  callbacks.setNotice(null);
  callbacks.setBusyUserId(userId);
  try {
    const { result, notice, reloadList = false } = await action();
    callbacks.setNotice(notice);
    if (reloadList) {
      await callbacks.reloadUsers();
    }
    return result;
  } catch (err) {
    callbacks.setError(err instanceof Error ? err.message : fallbackError);
    return null;
  } finally {
    callbacks.setBusyUserId(null);
  }
}

export async function toggleUserActive(user: UserSummaryDto, callbacks: UserActionCallbacks): Promise<void> {
  const nextState = !user.isActive;
  await runUserAction(user.id, 'Failed to update account state.', callbacks, async () => {
    await usersApi.updateState(user.id, { isActive: nextState });
    return {
      result: undefined,
      notice: `User "${user.username}" ${nextState ? 'activated' : 'deactivated'}.`,
      reloadList: true
    };
  });
}

export async function deleteUserAccount(user: UserSummaryDto, callbacks: UserActionCallbacks): Promise<void> {
  await runUserAction(user.id, 'Failed to delete user.', callbacks, async () => {
    await usersApi.remove(user.id);
    return {
      result: undefined,
      notice: `User "${user.username}" deleted.`,
      reloadList: true
    };
  });
}

export async function revokeUserPassword(user: UserSummaryDto, callbacks: UserActionCallbacks): Promise<void> {
  const response = await runUserAction(user.id, 'Failed to revoke password.', callbacks, async () => {
    const result = await usersApi.revokePassword(user.id);
    return {
      result,
      notice: `Password revoked for "${user.username}". Activation link generated.`
    };
  });
  if (response) {
    callbacks.onPasswordRevoked(response);
  }
}
