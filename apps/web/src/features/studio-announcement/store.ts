import { createStore } from 'zustand/vanilla';
import { readDismissed, saveDismissed } from './dismissed';

type Popup = { studioId: string; mode: 'entry' | 'all'; dismissed: Record<string, number> };
export function createAnnouncementStore(now: () => number = Date.now) {
  return createStore<{
    popup: Popup | null;
    checked: ReadonlySet<string>;
    open: (studioId: string, mode: Popup['mode']) => void;
    toggle: (key: string) => void;
    close: () => void;
  }>((set, get) => ({
    popup: null,
    checked: new Set(),
    open: (studioId, mode) => { get().close(); set({ popup: { studioId, mode, dismissed: readDismissed(undefined, now) }, checked: new Set() }); },
    toggle: key => set(state => { const checked = new Set(state.checked); if (checked.has(key)) checked.delete(key); else checked.add(key); return { checked }; }),
    close: () => { if (get().checked.size) saveDismissed(get().checked, undefined, now); set({ popup: null, checked: new Set() }); },
  }));
}
