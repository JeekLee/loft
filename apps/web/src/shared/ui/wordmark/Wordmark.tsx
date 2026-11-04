import { useTranslation } from "@/shared/lib/i18n";

type WordmarkProps = {
  /** `hero`: the login title. `compact`: an app header. */
  size?: "hero" | "compact";
  as?: "h1" | "span";
};

/**
 * "JEEKLEE'S" over "Loft" in the pixel font. Screen readers get the product name once
 * (`app.name`), not the two styled halves.
 */
export function Wordmark({ size = "hero", as: Tag = "h1" }: WordmarkProps) {
  const { t } = useTranslation();
  const hero = size === "hero";

  return (
    <Tag className={`flex flex-col font-pixel font-normal ${hero ? "items-center gap-2" : "items-start gap-0.5"}`}>
      <span className="sr-only">{t("app.name")}</span>
      <span aria-hidden="true" className="text-xs uppercase tracking-widest text-primary">
        {t("app.owner")}
      </span>
      <span aria-hidden="true" className={hero ? "text-4xl text-text" : "text-xl text-text"}>
        {t("app.shortName")}
      </span>
    </Tag>
  );
}
