export function togglePrivilegeSelection(current: readonly string[], name: string, checked: boolean): string[] {
  if (checked) {
    return current.includes(name) ? [...current] : [...current, name];
  }
  return current.filter((item) => item !== name);
}
