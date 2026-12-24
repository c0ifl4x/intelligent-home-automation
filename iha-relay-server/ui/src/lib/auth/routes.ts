export const ROUTES = {
  dashboard: { key: 'dashboard', routeId: '/(app)/(dashboard)', path: '/', label: 'Dashboard' },
  eventLogs: { key: 'event_logs', routeId: '/(app)/event-logs', path: '/event-logs', label: 'Event logs' },
  users: { key: 'users', routeId: '/(app)/users', path: '/users', label: 'Users and privileges' },
  settings: { key: 'settings', routeId: '/(app)/settings', path: '/settings', label: 'Settings' },
  login: { key: 'login', routeId: '/(auth)/login', path: '/login', label: 'Login' },
  changePassword: {
    key: 'change_password',
    routeId: '/(auth)/change-password',
    path: '/change-password',
    label: 'Change password'
  }
} as const;

export type NavItem = (typeof ROUTES)['dashboard' | 'eventLogs' | 'users' | 'settings'];
