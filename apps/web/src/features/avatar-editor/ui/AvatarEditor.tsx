import { useMutation } from "@tanstack/react-query";
import { type FormEvent, useId, useState } from "react";

import {
  type AvatarDirection,
  type AvatarManifest,
  AvatarPreview,
  nextDirection,
  randomLook,
  resolveAppearance,
  useAvatarManifest,
} from "@/entities/avatar";
import type { Viewer } from "@/entities/viewer";
import { useTranslation } from "@/shared/lib/i18n";
import { buttonClass } from "@/shared/ui/button";

import { type AvatarRequest, updateAvatar } from "../api/update-avatar";
import { avatarErrorMessage, manifestText } from "../model/messages";

type AvatarEditorProps = {
  /** The current look; `null` (onboarding) starts from the manifest default. */
  initial: Readonly<Record<string, string>> | null;
  submitLabel: string;
  /** The `Viewer` the server returned. */
  onSaved: (viewer: Viewer) => void;
  /** Random source of "아무거나 고르기"; default `Math.random`. */
  random?: () => number;
};

/**
 * The avatar editor of onboarding and settings: one radio group per axis of the art manifest (axes, options
 * and their i18n keys all come from the manifest), a walking preview that can be turned, and save.
 */
export function AvatarEditor(props: AvatarEditorProps) {
  const { t } = useTranslation();
  const { data: manifest, isError } = useAvatarManifest();

  if (manifest === undefined) {
    return isError ? (
      <p role="alert" className="text-sm text-danger">
        {t("avatar.editor.loadFailed")}
      </p>
    ) : (
      <p className="text-sm text-text-muted">{t("avatar.editor.loading")}</p>
    );
  }
  return <Editor manifest={manifest} {...props} />;
}

function Editor({ manifest, initial, submitLabel, onSaved, random = Math.random }: AvatarEditorProps & { manifest: AvatarManifest }) {
  const { t } = useTranslation();
  const errorId = useId();
  // Ids the manifest no longer has show (and save) as that axis's default (R11).
  const [look, setLook] = useState(() => resolveAppearance(manifest, initial ?? manifest.default));
  const [direction, setDirection] = useState<AvatarDirection>(manifest.directions[0] ?? "down");
  const mutation = useMutation({ mutationFn: updateAvatar, onSuccess: onSaved });

  const choose = (axis: string, option: string) => {
    if (mutation.isError) mutation.reset();
    setLook((current) => ({ ...current, [axis]: option }));
  };

  const submit = (event: FormEvent) => {
    event.preventDefault();
    mutation.mutate(look as AvatarRequest);
  };

  return (
    <form noValidate onSubmit={submit} aria-describedby={errorId} className="flex flex-col gap-6">
      <div className="flex flex-col gap-6 sm:flex-row sm:items-start">
        <div className="flex flex-col items-center gap-3 self-center sm:sticky sm:top-6 sm:self-start">
          <div className="hero-glow flex h-32 w-32 items-center justify-center rounded-lg border border-border bg-surface-raised">
            <div className="h-24 w-24">
              <AvatarPreview manifest={manifest} look={look} direction={direction} label={t("avatar.editor.preview")} />
            </div>
          </div>
          <button
            type="button"
            onClick={() => setDirection((d) => nextDirection(manifest, d))}
            className={`${buttonClass("secondary")} min-h-10`}
          >
            {t("avatar.editor.rotate")}
          </button>
        </div>
        <div className="flex min-w-0 flex-1 flex-col gap-5">
          {manifest.axes.map((axis) => (
            <fieldset key={axis.id} role="radiogroup" aria-labelledby={`${errorId}-${axis.id}`} className="flex flex-col gap-2">
              <legend id={`${errorId}-${axis.id}`} className="mb-2 text-sm font-semibold text-text">
                {manifestText(axis.nameKey)}
              </legend>
              <div className="flex flex-wrap gap-2">
                {axis.options.map((option) => (
                  <label key={option.id} className="relative">
                    <input
                      type="radio"
                      name={`${errorId}-${axis.id}`}
                      value={option.id}
                      checked={look[axis.id] === option.id}
                      onChange={() => choose(axis.id, option.id)}
                      className="peer sr-only"
                    />
                    <span
                      data-avatar-option
                      className="flex min-h-10 cursor-pointer items-center rounded-lg border border-border bg-bg px-3 text-sm text-text-muted transition-colors peer-checked:border-primary peer-checked:bg-surface-raised peer-checked:text-text peer-focus-visible:outline peer-focus-visible:outline-2 peer-focus-visible:outline-offset-2 peer-focus-visible:outline-primary"
                    >
                      {manifestText(option.nameKey)}
                    </span>
                  </label>
                ))}
              </div>
            </fieldset>
          ))}
        </div>
      </div>
      <div id={errorId} className="text-sm text-danger empty:hidden">
        {mutation.isError ? <p role="alert">{avatarErrorMessage(mutation.error)}</p> : null}
      </div>
      <div className="flex flex-wrap gap-3">
        <button
          type="button"
          onClick={() => {
            if (mutation.isError) mutation.reset();
            setLook(resolveAppearance(manifest, randomLook(manifest, random)));
          }}
          className={`${buttonClass("secondary")} min-h-10`}
        >
          {t("avatar.editor.randomize")}
        </button>
        <button type="submit" disabled={mutation.isPending} className={`${buttonClass("primary")} min-h-10`}>
          {mutation.isPending ? t("avatar.editor.saving") : submitLabel}
        </button>
      </div>
    </form>
  );
}
