import { useEffect } from "react";
import { useStore } from "zustand";

import { useTranslation } from "@/shared/lib/i18n";

import { dismissToast, type Toast, toastStore } from "./toast-store";

/** How long a toast stays (long enough to read the permission guidance). */
export const TOAST_MS = 6000;

/**
 * The toast stack: a polite live region at the top center of the screen, below the header. Each toast closes
 * by itself after `TOAST_MS` or with its close button (nothing important is only in a toast that vanishes
 * before it can be read: the same state also shows where it applies, e.g. the mic button's tooltip).
 */
export function Toaster() {
  const toasts = useStore(toastStore, (s) => s.toasts);
  return (
    <div
      role="status"
      aria-live="polite"
      className="pointer-events-none fixed inset-x-0 top-16 z-30 flex flex-col items-center gap-2 px-4"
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
      className={`pointer-events-auto flex w-full max-w-md items-center gap-3 rounded-lg border bg-surface-raised py-2 pl-4 pr-1 text-sm text-text shadow-lg ${
        toast.tone === "error" ? "border-danger" : "border-border"
      }`}
    >
      <p className="min-w-0 flex-1">{toast.message}</p>
      <button
        type="button"
        onClick={() => dismissToast(toast.id)}
        aria-label={t("common.dismiss")}
        className="flex size-10 shrink-0 items-center justify-center rounded-lg text-text-muted hover:text-text"
      >
        <span aria-hidden="true">×</span>
      </button>
    </div>
  );
}
