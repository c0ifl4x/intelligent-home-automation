import { authApi, type SessionUserDto } from '#lib/api/route/auth.ts';

interface SessionStoreState {
  loaded: boolean;
  authenticated: boolean;
  user: SessionUserDto | null;
  permissions: string[];
  allowedPatterns: string[];
}

export const session = $state<SessionStoreState>({
  loaded: false,
  authenticated: false,
  user: null,
  permissions: [],
  allowedPatterns: []
});

function matchesPattern(pathname: string, pattern: string): boolean {
  if (pattern === '/**') {
    return true;
  }
  if (pattern.endsWith('/**')) {
    const base = pattern.slice(0, -3);
    return pathname === base || pathname.startsWith(`${base}/`);
  }
  return pathname === pattern;
}

export function canAccessPath(pathname: string, allowedPatterns: readonly string[] = session.allowedPatterns): boolean {
  return allowedPatterns.some((pattern) => matchesPattern(pathname, pattern));
}

export async function refreshSession(): Promise<SessionStoreState> {
  try {
    const data = await authApi.me();
    session.loaded = true;
    session.authenticated = Boolean(data.authenticated);
    session.user = data.user ?? null;
    session.permissions = data.permissions ?? [];
    session.allowedPatterns = data.allowedPatterns ?? [];
  } catch {
    session.loaded = true;
    session.authenticated = false;
    session.user = null;
    session.permissions = [];
    session.allowedPatterns = [];
  }
  return session;
}

export function clearSession(): void {
  session.loaded = true;
  session.authenticated = false;
  session.user = null;
  session.permissions = [];
  session.allowedPatterns = [];
}

export async function signOut(): Promise<void> {
  try {
    await authApi.logout();
  } finally {
    clearSession();
  }
}
