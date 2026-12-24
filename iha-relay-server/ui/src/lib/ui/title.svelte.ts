const APP_TITLE_SUFFIX = 'IDS relay server';

export const pageTitleState = $state({
  section: ''
});

export function setPageTitle(section: string): void {
  pageTitleState.section = section;
}

export function formatPageTitle(section = pageTitleState.section): string {
  return section ? `${section} - ${APP_TITLE_SUFFIX}` : APP_TITLE_SUFFIX;
}
