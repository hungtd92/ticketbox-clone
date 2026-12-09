export function shortId(prefix: string, uuid: string): string {
  return `${prefix}-${uuid.replaceAll("-", "").slice(-6).toUpperCase()}`;
}
