import type { EmoteKind } from "@loft/protocol";
import { useState } from "react";

import { emotes, useWorld } from "@/entities/world";
import { useTranslation } from "@/shared/lib/i18n";
import { showToast } from "@/shared/ui/toast";
import { createRateLimiter } from "@/shared/lib/rate-limit";

/** Server limit: 3 emotes per second per person (plan), mirrored here as a soft limit. */
const EMOTES_PER_SECOND = 3;

/** The six fixed emotes; one tap shows it over the own avatar for 2 s (via the server's echo). */
export function EmoteBar({ onSent }: { onSent?: () => void } = {}) {
  const { t } = useTranslation();
  const world = useWorld();
  const [limiter] = useState(() => createRateLimiter({ max: EMOTES_PER_SECOND, windowMs: 1000, now: world.now }));

  const send = (kind: EmoteKind) => {
    if (!limiter.canTake()) {
      showToast(t("world.emote.tooFast"));
      return;
    }
    // Only an emote that actually went out counts against the limit.
    if (!world.sendEmote(kind)) {
      showToast(t("world.offline"));
      return;
    }
    limiter.take();
    onSent?.();
  };

  return (
    <div className="flex flex-col items-center gap-1">
      <div role="toolbar" aria-label={t("world.emote.bar")} className={`${onSent ? "grid grid-cols-3 gap-2" : "flex items-center gap-1"} rounded-full border border-border bg-surface-raised p-1`}>
        {emotes.map((emote) => (
          <button
            key={emote.kind}
            type="button"
            aria-label={t(emote.label)}
            title={t(emote.label)}
            onClick={() => send(emote.kind)}
            className="flex size-12 items-center justify-center rounded-full text-lg transition-colors hover:bg-surface active:bg-border"
          >
            {emote.emoji}
          </button>
        ))}
      </div>
      <div aria-hidden="true" className="min-h-4" />
    </div>
  );
}
