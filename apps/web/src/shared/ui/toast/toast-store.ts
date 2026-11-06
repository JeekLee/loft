import { createStore } from "zustand/vanilla";

export type ToastTone = "info" | "error";
export type Toast = { id: number; message: string; tone: ToastTone; detail?: string; dismissible?: boolean };

/** At most this many toasts at once; a newer one pushes the oldest out. */
const MAX_TOASTS = 1;

let nextId = 1;

/** App-wide toasts (M3 V7: mic permission guidance, report filed, block errors). Rendered by `<Toaster />`. */
export const toastStore = createStore<{ toasts: readonly Toast[] }>()(() => ({ toasts: [] }));

/** Shows an already translated message. Returns its id. */
export function showToast(message: string, tone: ToastTone = "info", options: Pick<Toast, "detail" | "dismissible"> = {}): number {
  const id = nextId++;
  const toasts = [...toastStore.getState().toasts, { id, message, tone, ...options }].slice(-MAX_TOASTS);
  toastStore.setState({ toasts });
  return id;
}

export function dismissToast(id: number): void {
  toastStore.setState({ toasts: toastStore.getState().toasts.filter((t) => t.id !== id) });
}

/** Tests: forget every toast. */
export function clearToasts(): void {
  toastStore.setState({ toasts: [] });
}
