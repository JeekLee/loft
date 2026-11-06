import { useEffect } from "react";
import { useStore } from "zustand";

import { useTranslation } from "@/shared/lib/i18n";

import { dismissToast, type Toast, toastStore } from "./toast-store";

/** How long a toast stays (long enough to read the permission guidance). */
export const TOAST_MS = 2800;

/** One compact global notice; persistent world states can defer mounting this surface. */
export function Toaster({ embedded = false }: { embedded?: boolean } = {}) {
  const toasts = useStore(toastStore, (s) => s.toasts);
  return (
    <div
      role="status"
      aria-live="polite"
      data-global-notice={toasts.length > 0 || undefined}
      className={embedded ? "pointer-events-none flex flex-col items-center" : "global-notice-host pointer-events-none fixed inset-0 z-30 flex items-center justify-center p-4"}
    >
      {toasts.map((toast) => (
        <ToastItem key={toast.id} toast={toast} />
      ))}
    </div>
  );
}

function ToastItem({ toast }: { toast: Toast }) {
  const { t } = useTranslation();
  useEffect(() => {
    const timer = setTimeout(() => dismissToast(toast.id), TOAST_MS);
    return () => clearTimeout(timer);
  }, [toast.id]);
  return (
    <div
      className={`centre-notice pointer-events-none flex w-full max-w-md items-center gap-3 rounded-lg border bg-surface-raised/90 py-2 pl-4 pr-1 text-sm text-text shadow-lg ${
        toast.tone === "error" ? "border-danger" : "border-border"
      }`}
    >
      <p className="min-w-0 flex-1">{toast.message}</p>
      <button
        type="button"
        onClick={() => dismissToast(toast.id)}
        aria-label={t("common.dismiss")}
        className="pointer-events-auto flex size-10 shrink-0 items-center justify-center rounded-lg text-text-muted hover:text-text"
      >
        <span aria-hidden="true">×</span>
      </button>
    </div>
  );
}
