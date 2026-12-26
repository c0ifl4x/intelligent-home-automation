export function extractAndClearHashToken(paramName = 'token'): string {
  if (typeof window === 'undefined') {
    return '';
  }
  const rawHash = window.location.hash.startsWith('#') ? window.location.hash.slice(1) : window.location.hash;
  const params = new URLSearchParams(rawHash);
  const token = (params.get(paramName) ?? '').trim();
  if (token) {
    window.history.replaceState(null, '', `${window.location.pathname}${window.location.search}`);
  }
  return token;
}
