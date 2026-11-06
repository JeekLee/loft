import { useMutation, useQueryClient } from "@tanstack/react-query";
import { type FormEvent, type ReactNode, useEffect, useId, useRef, useState } from "react";

import {
  isStaleStudioError,
  LengthCounter,
  refetchMyStudio,
  studioErrorMessage,
  studioIssueMessages,
  studioLocation,
  updateMyStudio,
} from "@/entities/studio";
import { type MyStudio, studioApi } from "@/shared/api/studio";
import { useTranslation } from "@/shared/lib/i18n";
import {
  checkPassword,
  checkStudioName,
  STUDIO_NAME_MAX_LENGTH,
  STUDIO_PASSWORD_MAX_LENGTH,
  STUDIO_PASSWORD_MIN_LENGTH,
} from "@/shared/lib/studio";
import { buttonClass } from "@/shared/ui/button";
import { Modal } from "@/shared/ui/modal";

type StudioOwnerPanelProps = {
  studio: MyStudio;
  beforeReturn?: ReactNode;
  computerLayout?: boolean;
  /** After the studio was returned (the cache already says "no studio"). */
  onReturned: () => void;
  /**
   * A stale-state error's message (STU-012: no studio any more), or null on a new attempt. Its refetch may remove this
   * panel, so the caller shows it outside the panel (final review M16).
   */
  onStale: (message: string | null) => void;
};

const inputClass = (invalid: boolean) =>
  `min-h-10 w-full rounded-lg border bg-bg px-4 py-2 text-base text-text transition-colors ${
    invalid ? "border-danger focus-visible:outline-danger" : "border-border focus:border-primary"
  }`;

/** The owner's studio: name and 위치, rename, lock (set / change password, unlock) and return. */
export function StudioOwnerPanel({ studio, onReturned, onStale, beforeReturn, computerLayout = false }: StudioOwnerPanelProps) {
  const { t } = useTranslation();
  return (
    <div className={computerLayout ? "computer-owner-panel flex flex-col gap-6" : "flex flex-col gap-6"}>
      {!computerLayout ? (
        <dl className="flex flex-col gap-2 text-sm">
          <Row label={t("studio.owner.name")}>
            <span className="font-semibold">{studio.name}</span>
          </Row>
          <Row label={t("studio.owner.location")}>{studioLocation(studio.floor, studio.slot)}</Row>
          <Row label={t("studio.owner.state")}>
            <span className={studio.locked ? "text-warm" : "text-live"}>
              {studio.locked ? t("studio.owner.locked") : t("studio.owner.open")}
            </span>
          </Row>
        </dl>
      ) : null}
      <RenameForm studio={studio} onStale={onStale} computerLayout={computerLayout} />
      <LockForm studio={studio} onStale={onStale} computerLayout={computerLayout} />
      {beforeReturn}
      <GiveBack studio={studio} onReturned={onReturned} onStale={onStale} computerLayout={computerLayout} />
    </div>
  );
}

function Row({ label, children }: { label: string; children: ReactNode }) {
  return (
    <div className="flex gap-4">
      <dt className="w-16 shrink-0 text-text-muted">{label}</dt>
      <dd className="min-w-0 break-words text-text">{children}</dd>
    </div>
  );
}

type OnStale = StudioOwnerPanelProps["onStale"];

/** One owner request: on STU-012 (no studio any more) the message goes to `onStale` and the state is refetched. */
function useOwnerMutation<TArg, TResult>(
  mutationFn: (arg: TArg) => Promise<TResult>,
  onSuccess: (result: TResult, arg: TArg) => void,
  onStale: OnStale,
  { gcTime }: { gcTime?: number } = {},
) {
  const queryClient = useQueryClient();
  return useMutation({
    mutationFn,
    ...(gcTime === undefined ? {} : { gcTime }),
    onMutate: () => onStale(null),
    onSuccess,
    onError: (error) => {
      if (!isStaleStudioError(error)) return;
      onStale(studioErrorMessage(error));
      void refetchMyStudio(queryClient);
    },
  });
}

/** A stale-state error is shown by the caller (`onStale`), not here. */
function Feedback({ error, done }: { error: unknown; done: ReactNode }) {
  return error && !isStaleStudioError(error) ? (
    <p role="alert" className="min-h-5 text-sm text-danger">
      {studioErrorMessage(error)}
    </p>
  ) : (
    <p role="status" className="min-h-5 text-sm text-live">
      {done}
    </p>
  );
}

function RenameForm({ studio, onStale, computerLayout }: { studio: MyStudio; onStale: OnStale; computerLayout?: boolean }) {
  const { t } = useTranslation();
  const queryClient = useQueryClient();
  const inputId = useId();
  const messageId = useId();
  const [value, setValue] = useState(studio.name);
  const previousName = useRef(studio.name);
  useEffect(() => {
    const previous = previousName.current;
    previousName.current = studio.name;
    setValue((draft) => draft === previous ? studio.name : draft);
  }, [studio.name]);
  const [touched, setTouched] = useState(false);
  const [done, setDone] = useState<string | null>(null);
  const mutation = useOwnerMutation(studioApi.rename, (next) => {
    updateMyStudio(queryClient, (state) => ({ ...state, studio: next }));
    setDone(t("studio.owner.rename.done", { name: next.name }));
  }, onStale);

  const check = checkStudioName(value);
  const issue = touched && !check.ok ? check.issue : null;

  const submit = (event: FormEvent) => {
    event.preventDefault();
    setTouched(true);
    if (!check.ok) return;
    setDone(null);
    mutation.mutate(check.value);
  };

  return (
    <form noValidate onSubmit={submit} className="flex flex-col gap-2">
      <div className="flex items-baseline justify-between gap-4">
        <label htmlFor={inputId} className="text-sm font-semibold text-text">
          {t(computerLayout ? "computer.renameLabel" : "studio.owner.rename.label")}
        </label>
        {computerLayout ? <span className="text-sm text-text-muted">{t("computer.counter", { count: Array.from(value.trim()).length, max: STUDIO_NAME_MAX_LENGTH })}</span> : <LengthCounter value={value.trim()} max={STUDIO_NAME_MAX_LENGTH} />}
      </div>
      <div className="flex flex-wrap gap-2">
        <input
          id={inputId}
          type="text"
          autoComplete="off"
          value={value}
          onChange={(event) => {
            setValue(event.target.value);
            setTouched(true);
            setDone(null);
            if (mutation.isError) mutation.reset();
          }}
          aria-invalid={issue !== null}
          aria-describedby={messageId}
          className={`${inputClass(issue !== null)} min-w-0 flex-1`}
        />
        <button type="submit" disabled={mutation.isPending} className={`${buttonClass("secondary")} min-h-10`}>
          {mutation.isPending ? t("studio.owner.rename.pending") : t("studio.owner.rename.submit")}
        </button>
      </div>
      <div id={messageId}>
        {issue !== null ? (
          <p aria-live="polite" className="min-h-5 text-sm text-danger">
            {studioIssueMessages.name(issue)}
          </p>
        ) : (
          <Feedback error={mutation.error} done={done} />
        )}
      </div>
    </form>
  );
}

function LockForm({ studio, onStale, computerLayout }: { studio: MyStudio; onStale: OnStale; computerLayout?: boolean }) {
  const { t } = useTranslation();
  const queryClient = useQueryClient();
  const headingId = useId();
  const inputId = useId();
  const hintId = useId();
  const messageId = useId();
  const [password, setPassword] = useState("");
  const [touched, setTouched] = useState(false);
  const [done, setDone] = useState<string | null>(null);

  const setLocked = (locked: boolean) =>
    updateMyStudio(queryClient, (state) => (state.studio ? { ...state, studio: { ...state.studio, locked } } : state));

  const lock = useOwnerMutation(studioApi.lock, () => {
    setDone(studio.locked ? t("studio.owner.lock.changedDone") : t("studio.owner.lock.lockedDone"));
    setPassword("");
    setTouched(false);
    setLocked(true);
  }, onStale, { gcTime: 0 }); // with lock.reset() after success: the plaintext leaves the cache at once (M20)
  const unlock = useOwnerMutation(studioApi.unlock, () => {
    setDone(t("studio.owner.lock.unlockedDone"));
    setPassword("");
    setTouched(false);
    setLocked(false);
  }, onStale);
  const pending = lock.isPending || unlock.isPending;

  const check = checkPassword(password);
  const issue = touched && !check.ok ? check.issue : null;

  const submit = (event: FormEvent) => {
    event.preventDefault();
    setTouched(true);
    if (!check.ok) return;
    setDone(null);
    unlock.reset();
    // The mutation's variables are the plaintext password: drop them once saved (final review M20). On an error they
    // stay until the next edit resets the mutation, so its message can show.
    lock.mutate(check.value, { onSuccess: () => lock.reset() });
  };

  return (
    <section aria-labelledby={headingId} className="flex flex-col gap-2">
      <h3 id={headingId} className="text-sm font-semibold text-text">
        {t(computerLayout ? "computer.lockHeading" : "studio.owner.lock.heading")}
      </h3>
      <p className="text-sm text-text-muted">
        {computerLayout ? t("computer.passwordHint") : studio.locked ? t("studio.owner.lock.lockedLead") : t("studio.owner.lock.openLead")}
      </p>
      <form noValidate onSubmit={submit} className="flex flex-col gap-2">
        <div className="flex items-baseline gap-2">
          <label htmlFor={inputId} className="text-sm text-text">
            {computerLayout || studio.locked ? t("studio.owner.lock.newPassword") : t("studio.owner.lock.password")}
          </label>
          <span id={hintId} className={computerLayout ? "sr-only" : "text-xs text-text-muted"}>
            {t("studio.owner.lock.hint", { min: STUDIO_PASSWORD_MIN_LENGTH, max: STUDIO_PASSWORD_MAX_LENGTH })}
          </span>
        </div>
        <div className="flex flex-wrap gap-2">
          <input
            id={inputId}
            type="password"
            autoComplete="new-password"
            value={password}
            onChange={(event) => {
              setPassword(event.target.value);
              setTouched(true);
              setDone(null);
              lock.reset();
              unlock.reset();
            }}
            aria-invalid={issue !== null}
            aria-describedby={`${hintId} ${messageId}`}
            className={`${inputClass(issue !== null)} min-w-0 flex-1`}
          />
          <button type="submit" disabled={pending} className={`${buttonClass("secondary")} min-h-10`}>
            {lock.isPending
              ? t("studio.owner.lock.pending")
              : studio.locked
                ? t("studio.owner.lock.change")
                : t(computerLayout ? "computer.lockSet" : "studio.owner.lock.set")}
          </button>
          {studio.locked ? (
            <button
              type="button"
              disabled={pending}
              onClick={() => {
                setDone(null);
                lock.reset();
                unlock.mutate(undefined);
              }}
              className={`${buttonClass("secondary")} min-h-10`}
            >
              {unlock.isPending ? t("studio.owner.lock.pending") : t(computerLayout ? "computer.unlock" : "studio.owner.lock.unlock")}
            </button>
          ) : null}
        </div>
      </form>
      <div id={messageId}>
        {issue !== null ? (
          <p aria-live="polite" className="min-h-5 text-sm text-danger">
            {studioIssueMessages.password(issue)}
          </p>
        ) : (
          <Feedback error={lock.error ?? unlock.error} done={done} />
        )}
      </div>
    </section>
  );
}

function GiveBack({ studio, onReturned, onStale, computerLayout }: { studio: MyStudio; onReturned: () => void; onStale: OnStale; computerLayout?: boolean }) {
  const { t } = useTranslation();
  const queryClient = useQueryClient();
  const [open, setOpen] = useState(false);
  const cancel = useRef<HTMLButtonElement>(null);
  const mutation = useOwnerMutation(studioApi.giveBack, () => {
    setOpen(false);
    updateMyStudio(queryClient, (state) => ({ ...state, studio: null }));
    void refetchMyStudio(queryClient);
    onReturned();
  }, onStale);
  const location = computerLayout ? t("computer.locationLabel", { floor: studio.floor, slot: studio.slot }) : studioLocation(studio.floor, studio.slot);

  return (
    <div>
      <button type="button" onClick={() => setOpen(true)} className={`${buttonClass("danger")} min-h-10`}>
        {t(computerLayout ? "computer.giveBack" : "studio.owner.giveBack.button")}
      </button>
      {open ? (
        <Modal
          title={t("studio.owner.giveBack.title")}
          initialFocusRef={cancel}
          onClose={() => {
            if (mutation.isPending) return;
            mutation.reset();
            setOpen(false);
          }}
        >
          <p className="text-sm text-text-muted">{t(computerLayout ? "computer.returnBody" : "studio.owner.giveBack.body", { name: studio.name, location })}</p>
          {mutation.isError && !isStaleStudioError(mutation.error) ? (
            <p role="alert" className="text-sm text-danger">
              {studioErrorMessage(mutation.error)}
            </p>
          ) : null}
          <div className="flex flex-wrap justify-end gap-3">
            <button ref={cancel} type="button" disabled={mutation.isPending} onClick={() => { mutation.reset(); setOpen(false); }} className={`${buttonClass("secondary")} min-h-10`}>
              {t("computer.cancel")}
            </button>
            <button
              type="button"
              onClick={() => mutation.mutate(undefined)}
              disabled={mutation.isPending}
              className={`${buttonClass("dangerSolid")} min-h-10 self-end`}
            >
              {mutation.isPending ? t("studio.owner.giveBack.pending") : t(computerLayout ? "computer.confirmReturn" : "studio.owner.giveBack.confirm")}
            </button>
          </div>
        </Modal>
      ) : null}
    </div>
  );
}
