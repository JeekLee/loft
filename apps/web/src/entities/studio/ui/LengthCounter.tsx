import { useTranslation } from "@/shared/lib/i18n";
import { codePointLength } from "@/shared/lib/studio";

/** "n자 남음" / "n자 넘음" for a field with a code-point limit. */
export function LengthCounter({ value, max }: { value: string; max: number }) {
  const { t } = useTranslation();
  const remaining = max - codePointLength(value);
  return (
    <span className={`text-xs ${remaining < 0 ? "text-danger" : "text-text-muted"}`}>
      {remaining < 0 ? t("studio.length.over", { count: -remaining }) : t("studio.length.remaining", { count: remaining })}
    </span>
  );
}
