import { usePerform, usePerformState } from "@/entities/perform";
import { useWorldState } from "@/entities/world";
import { features } from "@/shared/config/features";
import { useTranslation } from "@/shared/lib/i18n";

export function PerformTalkback() {
  const { t } = useTranslation();
  const perform = usePerform();
  const stage = usePerformState((s) => s.active);
  const self = useWorldState((s) => s.selfUserId);
  const people = useWorldState((s) => s.people);
  if (!features.perform || !stage || stage.performerUserId !== self) return null;
  return (
    <section aria-label={t("perform.talkback.region")} className="rounded-lg bg-bg p-3 text-center">
      <label className="flex min-h-10 items-center justify-center gap-2 text-sm text-text">
        <input
          type="checkbox"
          role="switch"
          checked={stage.talkbackEnabled}
          onChange={(event) => perform?.setTalkbackEnabled(event.target.checked)}
          className="size-4 accent-primary"
        />
        {t("perform.talkback.receive")}
      </label>
      <p role="status" className="text-sm text-live">
        {stage.talkbackEnabled
          ? stage.talkbackUserIds
              .map((id) =>
                t("perform.talkback.holder", {
                  name: people[id]?.name ?? t("perform.talkback.someone"),
                }),
              )
              .join(" · ")
          : null}
      </p>
    </section>
  );
}

export function PerformTurnNotice() {
  const { t } = useTranslation();
  const perform = usePerform();
  const item = usePerformState((s) => s.turnItemId);
  if (!features.perform || !item) return null;
  return (
    <div
      role="status"
      className="flex max-w-xl items-center gap-2 rounded-lg border border-primary bg-surface p-3 text-sm text-text"
    >
      <p>{t("perform.turn")}</p>
      <button
        type="button"
        onClick={() => perform?.store.setState({ turnItemId: null })}
        aria-label={t("perform.dismiss")}
        className="min-h-10 px-3 text-text-muted"
      >
        {t("perform.dismiss")}
      </button>
    </div>
  );
}
