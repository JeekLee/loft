import { useState } from "react";

type Props = { studioId: string; version: number; alt: string; large?: boolean };

/** The same-origin 20×20 image, enlarged without interpolation. Replacement/removal may return 404. */
export function DoorPhoto({ studioId, version, alt, large = false }: Props) {
  const src = `/api/studios/${encodeURIComponent(studioId)}/door-photo?v=${version}`;
  const [failed, setFailed] = useState<string | null>(null);
  if (failed === src) return null;
  return (
    <img
      src={src}
      alt={alt}
      onError={() => setFailed(src)}
      className={`${large ? "size-25 md:size-30" : "size-20"} shrink-0 bg-bg object-contain`}
      style={{ imageRendering: "pixelated" }}
    />
  );
}
