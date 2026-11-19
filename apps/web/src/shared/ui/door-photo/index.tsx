import { isLegacyDoorPhoto } from "@/shared/lib/door-photo";
import { useState } from "react";

type Props = { studioId: string; version: number; alt: string; large?: boolean };

/** The same-origin image; only legacy 20×20 photos use pixel rendering. Replacement/removal may return 404. */
export function DoorPhoto({ studioId, version, alt, large = false }: Props) {
  const src = `/api/studios/${encodeURIComponent(studioId)}/door-photo?v=${version}`;
  const [legacy, setLegacy] = useState<string | null>(null);
  const [failed, setFailed] = useState<string | null>(null);
  if (failed === src) return null;
  return (
    <img
      src={src}
      alt={alt}
      onLoad={(e) => setLegacy(isLegacyDoorPhoto(e.currentTarget) ? src : null)}
      onError={() => setFailed(src)}
      className={`${large ? "size-25 md:size-30" : "size-20"} shrink-0 bg-bg object-contain`}
      style={{ imageRendering: legacy === src ? "pixelated" : "auto" }}
    />
  );
}
