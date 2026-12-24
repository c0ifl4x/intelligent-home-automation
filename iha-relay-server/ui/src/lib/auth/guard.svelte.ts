import { ROUTES, type NavItem } from '#lib/auth/routes.ts';
import { canAccessPath, refreshSession, session, signOut } from '#lib/auth/session.svelte.ts';
import { goto } from '$app/navigation';
import { resolve } from '$app/paths';

type RouteKey = keyof typeof ROUTES;

type AppRouteId = (typeof ROUTES)[RouteKey]['routeId'];

const APP_NAV_ITEMS: readonly NavItem[] = [ROUTES.dashboard, ROUTES.eventLogs, ROUTES.users, ROUTES.settings];

const ROUTE_ID_TO_PATH = Object.fromEntries(Object.values(ROUTES).map((r) => [r.routeId, r.path])) as Record<
  AppRouteId,
  string
>;

export function toNavHref(item: NavItem): string {
  return resolve(item.routeId);
}

export function getVisibleNavItems(allowedPatterns: readonly string[]): NavItem[] {
  return APP_NAV_ITEMS.filter((item) => canAccessPath(item.path, allowedPatterns));
}

function resolveGuardTarget(pathname: string): AppRouteId | null {
  if (!session.authenticated) {
    return ROUTES.login.routeId;
  }
  if (!canAccessPath(pathname, session.allowedPatterns)) {
    return ROUTES.dashboard.routeId;
  }
  return null;
}

async function gotoRoute(routeId: AppRouteId): Promise<void> {
  const url = resolve(routeId);
  await goto(url, { replace: true });
}

async function redirectIfNeeded(pathname: string, awaitNavigation: boolean): Promise<void> {
  const target = resolveGuardTarget(pathname);
  if (!target || ROUTE_ID_TO_PATH[target] === pathname) {
    return;
  }
  const nav = gotoRoute(target);
  if (awaitNavigation) {
    await nav;
  } else {
    void nav;
  }
}

export async function bootstrapAppSession(pathname: string): Promise<void> {
  await refreshSession();
  await redirectIfNeeded(pathname, true);
}

export function syncAppRouteGuard(pathname: string): void {
  if (!session.loaded) {
    return;
  }
  void redirectIfNeeded(pathname, false);
}

export async function logoutAndRedirect(): Promise<void> {
  await signOut();
  await gotoRoute(ROUTES.login.routeId);
}

function resolveAuthGuardTarget(pathname: string): AppRouteId | null {
  if (session.authenticated && pathname === ROUTES.login.path) {
    return ROUTES.dashboard.routeId;
  }
  return null;
}

export async function bootstrapAuthSession(pathname: string): Promise<void> {
  if (!session.loaded) {
    await refreshSession();
  }
  const target = resolveAuthGuardTarget(pathname);
  if (target && ROUTE_ID_TO_PATH[target] !== pathname) {
    await gotoRoute(target);
  }
}

export function syncAuthRouteGuard(pathname: string): void {
  if (!session.loaded) {
    return;
  }
  const target = resolveAuthGuardTarget(pathname);
  if (target && ROUTE_ID_TO_PATH[target] !== pathname) {
    void gotoRoute(target);
  }
}
