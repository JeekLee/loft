import { useMutation } from "@tanstack/react-query";
import { type FormEvent, useId, useState } from "react";

import { playbackErrorKey } from "@/entities/playback";
import { useTranslation } from "@/shared/lib/i18n";
import { buttonClass } from "@/shared/ui/button";

import {
  DEFAULT_DELAY_MS,
  DELAY_MAX_MS,
  DELAY_MIN_MS,
  DELAY_STEP_MS,
  formatDelaySeconds,
  isValidDelay,
  snapDelay,
} from "../model/delay";

type DelayFieldProps = {
  /** The channel's setting now; `null` when it couldn't be read (starts at the default, and any value can be saved). */
  valueMs: number | null;
  /** `PUT …/delay` (studio or hall). */
  save: (delayMs: number) => Promise<void>;
  onSaved?: (delayMs: number) => void;
  /** Accessible name of the slider when one page shows several (admin); default "재생 지연". */
  label?: string;
  hint?: string;
  fixedDecimals?: boolean;
  /** Announce the save here; `false` when the parent announces it (one message for screen readers, review M4). */
  showStatus?: boolean;
};

/**
 * "재생 지연" D (plan P9): a 0.4–1.5 s slider in 0.05 s steps and 저장, with the hint "다음 곡부터 적용돼요". Used by the
 * owner on the studio computer and by admins for public studios and the 1층 hall. Errors (PLY-006/009, 429) stay here.
 */
export function DelayField({ valueMs, save, onSaved, label, hint, fixedDecimals = false, showStatus = true }: DelayFieldProps) {
  const { t } = useTranslation();
  const id = useId();
  const [draft, setDraft] = useState(snapDelay(valueMs ?? DEFAULT_DELAY_MS));
  const [saved, setSaved] = useState<number | null>(null);
  const mutation = useMutation({
    mutationFn: (delayMs: number) => save(delayMs),
    onMutate: () => setSaved(null),
    onSuccess: (_, delayMs) => {
      setSaved(delayMs);
      onSaved?.(delayMs);
    },
  });
  const current = saved ?? valueMs;
  const format = (ms: number) => fixedDecimals ? (ms / 1000).toFixed(2) : formatDelaySeconds(ms);
  const seconds = format(draft);

  const submit = (event: FormEvent) => {
    event.preventDefault();
    if (!isValidDelay(draft) || mutation.isPending) return;
    mutation.mutate(draft);
  };

  return (
    <form onSubmit={submit} noValidate className="flex flex-col gap-2">
      <div className="flex items-center justify-between gap-2">
        <label htmlFor={`${id}-delay`} className="text-sm font-semibold text-text">
          {label ?? t("settings.studio.delay.label")}
        </label>
        <output htmlFor={`${id}-delay`} className="text-sm tabular-nums text-text">
          {t("settings.studio.delay.value", { seconds })}
        </output>
      </div>
      <div className="flex flex-wrap items-center gap-3">
        <input
          id={`${id}-delay`}
          type="range"
          min={DELAY_MIN_MS}
          max={DELAY_MAX_MS}
          step={DELAY_STEP_MS}
          value={draft}
          aria-valuetext={t("settings.studio.delay.value", { seconds })}
          aria-describedby={`${id}-hint`}
          disabled={mutation.isPending}
          onChange={(event) => setDraft(snapDelay(Number(event.target.value)))}
          className="min-h-10 min-w-0 flex-1 accent-primary"
        />
        <button
          type="submit"
          disabled={mutation.isPending || draft === current}
          className={`${buttonClass("secondary")} min-h-10`}
        >
          {mutation.isPending ? t("settings.studio.delay.saving") : t("settings.studio.delay.save")}
        </button>
      </div>
      <p id={`${id}-hint`} className="text-xs text-text-muted">
        {hint ?? t("settings.studio.delay.hint")}
      </p>
      {showStatus ? (
        <p role="status" className="text-sm text-live empty:hidden">
          {saved !== null ? t("settings.studio.delay.saved", { seconds: format(saved) }) : null}
        </p>
      ) : null}
      {mutation.isError ? (
        <p role="alert" className="text-sm text-danger">
          {t(playbackErrorKey(mutation.error))}
        </p>
      ) : null}
    </form>
  );
}
