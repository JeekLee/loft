import { features } from "@/shared/config/features";
import { useTranslation } from "@/shared/lib/i18n";

import { usePerformState } from "./perform-context";

export function PerformStatus({ itemId, name }: { itemId: string; name: string }) {
  const { t } = useTranslation();
  const stage = usePerformState((s) => s.active);
  if (!features.perform) return null;
  return (
    <p className="text-xs text-text-muted">
      {t(stage?.itemId === itemId ? "perform.status.singing" : "perform.status.normal", { name })}
    </p>
  );
}
