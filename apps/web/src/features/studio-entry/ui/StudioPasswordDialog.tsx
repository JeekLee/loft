import { type FormEvent, useId, useRef, useState } from "react";

import { type StudioEntry, useWorld, useWorldState, worldNoticeKey } from "@/entities/world";
import { useTranslation } from "@/shared/lib/i18n";
import { buttonClass } from "@/shared/ui/button";
import { Modal } from "@/shared/ui/modal";

/**
 * The password dialog of a locked studio (M4). A door sends EnterStudio without a password first (the owner
 * walks in); when the server answers STU-002 the world store marks the entry `askPassword` and this opens.
 * Wrong password (STU-003) and too many attempts (STU-004) are shown here; StudioEntered or Cancel closes it
 * (Cancel and Escape wait while a check is pending). The typed password is cleared once sent.
 * The password lives only in this input and the EnterStudio sent from it — never in the store or telemetry.
 */
export function StudioPasswordDialog() {
  const entry = useWorldState((s) => (s.entry?.askPassword ? s.entry : null));
  if (!entry) return null;
  // Keyed by studio: another studio's dialog starts empty.
  return <PasswordForm key={entry.visit?.userId ?? entry.studioId} entry={entry} />;
}

function PasswordForm({ entry }: { entry: StudioEntry }) {
  const { t } = useTranslation();
  const world = useWorld();
  const inputId = useId();
  const leadId = useId();
  const inputRef = useRef<HTMLInputElement>(null);
  const [password, setPassword] = useState("");

  const submit = (event: FormEvent) => {
    event.preventDefault();
    if (entry.pending || password.length === 0) return;
    // Sent once, then cleared: a wrong one is not resubmitted by accident (5 tries per 10 minutes).
    if (entry.visit ? world.visitFriendStudio(entry.visit, password) : world.enterStudio(entry.studioId, password)) setPassword("");
    inputRef.current?.focus();
  };

  const visitTitle = entry.visit && (entry.name.startsWith(`${entry.visit.owner}의`) ? entry.name : t("friends.visitDialog.title", { owner: entry.visit.owner, studio: entry.name }));
  const title = visitTitle || (entry.name
    ? t("world.studio.password.title", { name: entry.name })
    : t("world.studio.password.titleUnnamed"));

  return (
    <Modal hideCloseButton title={title} onClose={world.cancelStudioEntry} initialFocusRef={inputRef}>
      <form noValidate onSubmit={submit} className="flex flex-col gap-3">
        {entry.visit ? <p className="text-sm text-text-muted">{t("friends.visitDialog.subtitle", { floor: entry.visit.floorNumber })}</p> : null}
        <p id={leadId} className="text-sm text-text-muted">
          {t(entry.visit ? "friends.visitDialog.lead" : "world.studio.password.lead")}
        </p>
        <label htmlFor={inputId} className="text-sm font-semibold text-text">
          {t("world.studio.password.label")}
        </label>
        <input
          ref={inputRef}
          id={inputId}
          type="password"
          autoComplete="off"
          value={password}
          onChange={(event) => setPassword(event.target.value)}
          aria-invalid={entry.error !== null}
          aria-describedby={leadId}
          className={`${entry.visit ? "min-h-12" : "min-h-10"} w-full rounded-lg border bg-bg px-4 py-2 text-base text-text transition-colors ${
            entry.error !== null ? "border-danger" : "border-border focus:border-primary"
          }`}
        />
        <p role="alert" className="min-h-5 text-sm text-danger">
          {entry.error !== null ? t(worldNoticeKey(entry.error)) : ""}
        </p>
        <div className="flex flex-wrap justify-end gap-2">
          {/* While the check is pending its reply decides (a cancel could not stop StudioEntered). */}
          <button
            type="button"
            onClick={world.cancelStudioEntry}
            aria-disabled={entry.pending}
            className={`${buttonClass("secondary")} ${entry.visit ? "min-h-12" : "min-h-10"} aria-disabled:cursor-not-allowed aria-disabled:opacity-60`}
          >
            {t("world.studio.password.cancel")}
          </button>
          {/* aria-disabled while waiting: a disabled button would drop the focus out of the dialog (W6 I1). */}
          <button
            type="submit"
            disabled={password.length === 0}
            aria-disabled={entry.pending || password.length === 0}
            className={`${buttonClass("primary")} ${entry.visit ? "min-h-12" : "min-h-10"}`}
          >
            {entry.pending ? t("world.studio.password.pending") : t("world.studio.password.submit")}
          </button>
        </div>
      </form>
    </Modal>
  );
}
