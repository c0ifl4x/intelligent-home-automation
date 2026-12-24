export const ERROR_MESSAGES = {
  INVALID_CREDENTIALS: 'Invalid username or password.',
  SESSION_INVALID: 'Your session has expired. Sign in again.',
  SESSION_NOT_FOUND: 'Session was not found. Sign in again.',
  SESSION_CREATE_FAILED: 'Could not start a session. Try again.',
  SESSION_DESTROY_FAILED: 'Could not close the session cleanly.',
  FORBIDDEN: 'You do not have permission to perform this action.',
  CONFLICT: 'This operation conflicts with the current server state.',
  INVALID_BODY: 'Check the submitted fields and try again.',
  INTERNAL_ERROR: 'Unexpected server error. Try again later.',
  PASSWORD_MISMATCH: 'New password and confirmation do not match.',
  PASSWORD_TOO_WEAK: 'New password does not meet security requirements.',
  PASSWORD_CHANGE_FAILED: 'Could not change the password. Try again.',
  USER_ALREADY_EXISTS: 'A user with this name already exists.'
} as const satisfies Record<string, string>;

export type ApiErrorCode = keyof typeof ERROR_MESSAGES;

export const CODE_TO_FIELD: Partial<Record<ApiErrorCode, string>> = {
  PASSWORD_MISMATCH: 'repeatNewPassword',
  PASSWORD_TOO_WEAK: 'newPassword',
  INVALID_BODY: 'username'
};
