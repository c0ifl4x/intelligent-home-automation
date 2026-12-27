import {
  authApi,
  permissionResourceKeys,
  type PermissionMatrix,
  type PermissionResourceKey,
  type ResourceAccessDto,
  type SessionUserDto
} from '#lib/api/route/auth.ts';

export const EMPTY_PERMISSION_MATRIX: PermissionMatrix = {
  env_status: {},
  doorbell: {},
  users: {},
  system_settings: {}
};

interface SessionStoreState {
  loaded: boolean;
  authenticated: boolean;
  isAdmin: boolean;
  panelAccess: boolean;
  user: SessionUserDto | null;
  permissions: string[];
  access: PermissionMatrix;
  allowedPatterns: string[];
}

export const session = $state<SessionStoreState>({
  loaded: false,
  authenticated: false,
  isAdmin: false,
  panelAccess: false,
  user: null,
  permissions: [],
  access: structuredClone(EMPTY_PERMISSION_MATRIX),
  allowedPatterns: []
});

function fromBackendAccess(
  rawAccess: Partial<Record<PermissionResourceKey, ResourceAccessDto>> | undefined,
  isAdmin: boolean
): PermissionMatrix {
  const result = {} as PermissionMatrix;
  for (const key of permissionResourceKeys) {
    const entry = rawAccess?.[key];
    if (!entry) {
      result[key] = isAdmin ? { read: true, write: true } : {};
      continue;
    }
    const next: ResourceAccessDto = {};
    if ('read' in entry && entry.read !== undefined) {
      next.read = isAdmin || entry.read || Boolean(entry.write);
    }
    if ('write' in entry && entry.write !== undefined) {
      next.write = isAdmin || entry.write;
    }
    result[key] = next;
  }
  return result;
}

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
  if (!session.authenticated || !session.panelAccess) {
    return false;
  }
  return allowedPatterns.some((pattern) => matchesPattern(pathname, pattern));
}

export function hasResourceAccess(resource: PermissionResourceKey, mode: keyof ResourceAccessDto = 'read'): boolean {
  if (session.isAdmin) {
    return true;
  }
  const entry = session.access[resource];
  if (!entry) {
    return false;
  }
  if (mode === 'write') {
    return Boolean(entry.write);
  }
  return Boolean(entry.read ?? entry.write);
}

export async function refreshSession(): Promise<SessionStoreState> {
  try {
    const data = await authApi.me();
    const isAdmin = Boolean(data.isAdmin);
    session.loaded = true;
    session.authenticated = Boolean(data.authenticated);
    session.isAdmin = isAdmin;
    session.panelAccess = Boolean(data.panelAccess ?? isAdmin);
    session.user = data.user ?? null;
    session.permissions = data.permissions ?? [];
    session.access = fromBackendAccess(data.access, isAdmin);
    session.allowedPatterns = data.allowedPatterns ?? [];
  } catch {
    clearSession();
  }
  return session;
}

export function clearSession(): void {
  session.loaded = true;
  session.authenticated = false;
  session.isAdmin = false;
  session.panelAccess = false;
  session.user = null;
  session.permissions = [];
  session.access = structuredClone(EMPTY_PERMISSION_MATRIX);
  session.allowedPatterns = [];
}

export async function signOut(): Promise<void> {
  try {
    await authApi.logout();
  } finally {
    clearSession();
  }
}

export async function ensureSessionLoaded(): Promise<void> {
  if (!session.loaded) {
    await refreshSession();
  }
}
