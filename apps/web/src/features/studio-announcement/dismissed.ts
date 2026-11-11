export const DISMISSED_STORAGE_KEY = 'loft.studioAnnouncements.dismissed.v1';
const WEEK = 7 * 86400000;
type StorageAccess = () => Pick<Storage, 'getItem' | 'setItem'>;
const browserStorage: StorageAccess = () => window.localStorage;
export const dismissalKey = ({ id, version }: { id: string; version: number }) => `${id}:${version}`;

/** Reading includes pruning; a blocked getter, read or write means nothing is dismissed. */
export function readDismissed(access: StorageAccess = browserStorage, now: () => number = Date.now): Record<string, number> {
  try {
    const storage = access();
    const raw: unknown = JSON.parse(storage.getItem(DISMISSED_STORAGE_KEY) ?? '{}');
    const entries = raw && typeof raw === 'object' && !Array.isArray(raw) ? Object.entries(raw) : [];
    const pruned = Object.fromEntries(entries.filter((entry): entry is [string, number] => typeof entry[1] === 'number' && Number.isFinite(entry[1]) && entry[1] > now()).sort((a, b) => b[1] - a[1]).slice(0, 200));
    storage.setItem(DISMISSED_STORAGE_KEY, JSON.stringify(pruned));
    return pruned;
  } catch { return {}; }
}
export function saveDismissed(keys: Iterable<string>, access: StorageAccess = browserStorage, now: () => number = Date.now) {
  try {
    const entries = readDismissed(access, now);
    for (const key of keys) entries[key] = now() + WEEK;
    const pruned = Object.fromEntries(Object.entries(entries).sort((a, b) => b[1] - a[1]).slice(0, 200));
    access().setItem(DISMISSED_STORAGE_KEY, JSON.stringify(pruned));
  } catch { /* Storage is optional; the next entry shows notices again. */ }
}
