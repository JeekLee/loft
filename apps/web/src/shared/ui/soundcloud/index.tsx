import { useState } from "react";
import "./soundcloud.css";
import { useTranslation } from "@/shared/lib/i18n";

/** Small vector cloud mark, drawn here; no third-party raster asset or network request. */
export function SoundCloudMark() {
  return <svg data-soundcloud-mark aria-hidden="true" viewBox="0 0 32 20" className="h-5 w-8 shrink-0" fill="currentColor">
    <path d="M1 11h2v5H1zm4-3h2v9H5zm4-3h2v12H9zm4-2h2v14h-2zm4 1a7 7 0 0 1 12 5 4 4 0 1 1-1 8H17z" />
  </svg>;
}
export function SoundCloudCredit({ url, className = "", compact = false, label: customLabel }: { url: string | null; className?: string; compact?: boolean; label?: string }) {
  const { t } = useTranslation();
  const label = customLabel ?? t("playback.soundcloud.listen");
  const presentation = compact ? "soundcloud-credit-compact" : "";
  const content = <><SoundCloudMark /><span data-soundcloud-credit-label>{label}</span></>;
  if (!url) return <span data-soundcloud-credit aria-label={compact ? label : undefined} title={compact ? label : undefined} className={`flex min-h-12 items-center gap-1 text-xs text-text-muted ${presentation} ${className}`}>{content}</span>;
  return <a data-soundcloud-credit aria-label={compact ? label : undefined} title={compact ? label : undefined} href={url} target="_blank" rel="noopener noreferrer"
    className={`flex min-h-12 items-center gap-1 text-xs text-primary underline underline-offset-4 focus-visible:outline focus-visible:outline-primary ${presentation} ${className}`}>
    {content}
  </a>;
}
export function SoundCloudArtwork({ url, className = "size-24" }: { url?: string | null; className?: string }) {
  const [failed, setFailed] = useState<string | null>(null);
  return url && url !== failed ? <img src={url} onError={() => setFailed(url)} alt="" style={{ imageRendering: "auto" }} className={`${className} shrink-0 rounded-lg object-cover`} />
    : <svg data-soundcloud-art-fallback aria-hidden="true" viewBox="0 0 96 96" className={`${className} shrink-0 rounded-lg bg-bg text-primary`}>
      <circle cx="48" cy="48" r="38" fill="currentColor" opacity="0.15" /><circle cx="48" cy="48" r="25" fill="none" stroke="currentColor" /><circle cx="48" cy="48" r="8" fill="currentColor" />
    </svg>;
}
/** Loft metadata replaces all provider player chrome, including admission previews. */
export function SoundCloudCard({ title, artist, artwork, url }: { title: string; artist: string; artwork?: string | null; url: string | null }) {
  return <div data-soundcloud-card className="flex min-w-0 items-center gap-3 rounded-lg bg-bg p-3">
    <SoundCloudArtwork url={artwork} />
    <div className="flex min-w-0 flex-1 flex-col gap-1">
      <p className="break-words font-semibold text-text">{title}</p>
      <p className="break-words text-sm text-text-muted">{artist}</p>
      <SoundCloudCredit url={url} compact />
    </div>
  </div>;
}
