import { useMutation, useQueryClient } from "@tanstack/react-query";
import { type KeyboardEvent, useEffect, useId, useRef, useState } from "react";
import { createPortal } from "react-dom";
import { useNavigate } from "react-router";

import { clearViewerSession, type ViewerNickname } from "@/entities/viewer";
import { isApiError } from "@/shared/api/http";
import { features } from "@/shared/config/features";
import { pushOverlay } from "@/shared/ui/overlay";
import { layer } from "@/shared/ui/tokens";
import { loginNoticePath, routePaths } from "@/shared/config/routes";
import { useTranslation } from "@/shared/lib/i18n";
import { buttonClass } from "@/shared/ui/button";

import { deleteAccount } from "../api/delete-account";

type DeleteAccountButtonProps = {
  nickname: ViewerNickname;
};

/** "탈퇴하기" → a confirm dialog with irreversible wording → `DELETE /api/me` → `/login`. */
export function DeleteAccountButton({ nickname }: DeleteAccountButtonProps) {
  const { t } = useTranslation();
  const [open, setOpen] = useState(false);
  const triggerRef = useRef<HTMLButtonElement>(null);

  const close = () => {
    setOpen(false);
    triggerRef.current?.focus();
  };

  return (
    <>
      <button ref={triggerRef} type="button" onClick={() => setOpen(true)} className={buttonClass("danger")}>
        {t("deleteAccount.button")}
      </button>
      {open ? <ConfirmDeleteDialog nickname={nickname} onCancel={close} returnFocus={triggerRef.current} /> : null}
    </>
  );
}

function ConfirmDeleteDialog({ nickname, onCancel, returnFocus }: { nickname: ViewerNickname; onCancel: () => void; returnFocus: HTMLElement | null }) {
  const { t } = useTranslation();
  const titleId = useId();
  const bodyId = useId();
  const dialogRef = useRef<HTMLDivElement>(null);
  const queryClient = useQueryClient();
  const navigate = useNavigate();

  const deleted = () => {
    clearViewerSession(queryClient);
    void navigate(routePaths.login, { replace: true });
  };
  const mutation = useMutation({
    mutationFn: deleteAccount,
    onSuccess: deleted,
    // 401: the session ended (expired, or logged out in another tab) and the account was NOT
    // deleted. Don't let that look like success: /login says so and asks to log in and retry.
    onError: (error) => {
      if (!isApiError(error, 401)) return;
      clearViewerSession(queryClient);
      void navigate(loginNoticePath("delete-session-expired"), { replace: true });
    },
  });

  const [container] = useState(() => document.createElement("div"));
  const cancelRef = useRef<HTMLButtonElement>(null);
  const cancel = useRef(onCancel);
  cancel.current = onCancel;
  const pending = useRef(mutation.isPending);
  pending.current = mutation.isPending;
  useEffect(() => {
    if (!features.uiV2) return;
    document.body.append(container);
    return pushOverlay({
      container,
      panel: dialogRef.current!,
      baseLayer: layer.panel,
      onClose: () => { if (!pending.current) cancel.current(); },
      initialFocus: () => cancelRef.current,
      returnFocus,
    });
  }, [container, returnFocus]);

  // Escape cancels; Tab stays inside the dialog (modal).
  const onKeyDown = (event: KeyboardEvent<HTMLDivElement>) => {
    if (features.uiV2) return; // The shared stack owns keyboard input in the game window.
    if (event.key === "Escape" && !mutation.isPending) {
      event.stopPropagation();
      onCancel();
      return;
    }
    if (event.key !== "Tab") return;
    const focusable = [...(dialogRef.current?.querySelectorAll<HTMLElement>("button:not([disabled])") ?? [])];
    const first = focusable[0];
    const last = focusable[focusable.length - 1];
    if (!first || !last) return;
    if (event.shiftKey && document.activeElement === first) {
      event.preventDefault();
      last.focus();
    } else if (!event.shiftKey && document.activeElement === last) {
      event.preventDefault();
      first.focus();
    }
  };

  const dialog = (
    <div className="fixed inset-0 z-10 flex items-center justify-center bg-bg/80 p-6">
      <div
        ref={dialogRef}
        role="alertdialog"
        aria-modal="true"
        aria-labelledby={titleId}
        aria-describedby={bodyId}
        onKeyDown={onKeyDown}
        className="flex w-full max-w-md flex-col gap-4 rounded-lg border border-danger bg-surface-raised p-6"
      >
        <h2 id={titleId} className="text-lg font-semibold text-text">
          {t("deleteAccount.dialog.title")}
        </h2>
        <p id={bodyId} className="text-sm text-text-muted">
          {t("deleteAccount.dialog.body", { display: nickname.display })}
        </p>
        {mutation.isError && !isApiError(mutation.error, 401) ? (
          <p role="alert" className="text-sm text-danger">
            {t("deleteAccount.dialog.failed")}
          </p>
        ) : null}
        <div className="flex justify-end gap-3">
          <button
            type="button"
            ref={cancelRef}
            autoFocus
            onClick={onCancel}
            disabled={mutation.isPending}
            className={buttonClass("secondary")}
          >
            {t("deleteAccount.dialog.cancel")}
          </button>
          <button
            type="button"
            onClick={() => mutation.mutate()}
            disabled={mutation.isPending}
            className={buttonClass("dangerSolid")}
          >
            {mutation.isPending ? t("deleteAccount.dialog.pending") : t("deleteAccount.dialog.confirm")}
          </button>
        </div>
      </div>
    </div>
  );
  return features.uiV2 ? createPortal(dialog, container) : dialog;
}
