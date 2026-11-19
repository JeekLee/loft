import { isLegacyDoorPhoto } from "@/shared/lib/door-photo";
import { type CSSProperties } from "react";
import { useTranslation } from "@/shared/lib/i18n";
import { doorPreview } from "@/shared/ui/tokens";
/** Integer art zoom: the processed photo shown on the corridor door. */
export function DoorPreview({
  name,
  photo,
  color = "VIOLET",
  zoom = 4,
  caption = name,
}: {
  name: string;
  photo?: string;
  color?: string;
  zoom?: 2 | 3 | 4;
  caption?: string;
}) {
  const { t } = useTranslation();
  const geometry = Object.fromEntries(
    Object.entries(doorPreview)
      .filter(([key]) => !["cropSize", "photoEnlarged"].includes(key))
      .map(([key, value]) => [`--door-${key}`, `${(parseFloat(value) * zoom) / 3}px`]),
  ) as CSSProperties;
  return (
    <div className="management-door">
      <div
        className="management-door-preview"
        style={geometry}
        role="img"
        aria-label={t("management.photo.previewAlt")}
      >
        <strong className={`plate-${color.toLowerCase()}`}>
          <span className="truncate">{name}</span>
        </strong>
        {photo && <img src={photo} alt="" onLoad={(e) => { e.currentTarget.style.imageRendering = isLegacyDoorPhoto(e.currentTarget) ? "pixelated" : "auto"; }} />}
      </div>
      {caption && <p>{caption}</p>}
    </div>
  );
}
