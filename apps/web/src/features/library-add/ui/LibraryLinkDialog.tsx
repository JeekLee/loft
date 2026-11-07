import { useEffect, useState } from "react";
import { FolderPickerTree, libraryErrorKey, useLibrary, useLibraryMutations } from "@/entities/library";
import { libraryApi } from "@/shared/api/library";
import type { LibraryResolvedSoundCloud } from "@/shared/api/library";
import { useTranslation } from "@/shared/lib/i18n";
import { type LoadSoundCloudPreviewApi, soundCloudUrl, useSoundCloudPreview } from "@/shared/lib/soundcloud";
import { formatSongTime } from "@/shared/lib/playback";
import { SoundCloudCard } from "@/shared/ui/soundcloud";
import { tokens } from "@/shared/ui/tokens";
import { Modal } from "@/shared/ui/modal";
import { buttonClass } from "@/shared/ui/button";
export function LibraryLinkDialog({ folderId, loadApi, onClose, onSaved }: { folderId: string | null; loadApi: LoadSoundCloudPreviewApi; onClose: () => void; onSaved: (message: string) => void }) {
  const { t } = useTranslation(); const query = useLibrary(); const mutations = useLibraryMutations();
  const [creatingFolder, setCreatingFolder] = useState(false);
  const [raw, setRaw] = useState(""); const [ids, setIds] = useState<string[]>(folderId ? [folderId] : []);
  const [resolution, setResolution] = useState<{ input: string; track?: LibraryResolvedSoundCloud; error?: unknown } | null>(null);
  const [host, setHost] = useState<HTMLDivElement | null>(null);
  const extracted = soundCloudUrl(raw);
  useEffect(() => {
    if (!extracted) return;
    const controller = new AbortController();
    const timer = setTimeout(() => { libraryApi.resolveSoundCloud(extracted, controller.signal).then(track => { if (!controller.signal.aborted) setResolution({ input: extracted, track }); }, error => { if (!controller.signal.aborted) setResolution({ input: extracted, error }); }); }, 300);
    return () => { clearTimeout(timer); controller.abort(); };
  }, [extracted]);
  const track = resolution?.input === extracted ? resolution.track : undefined;
  const preview = useSoundCloudPreview(track?.url ?? null, host, loadApi);
  const error = raw.trim() && !extracted ? t("playback.soundcloud.invalid")
    : resolution?.input === extracted && resolution.error ? t(libraryErrorKey(resolution.error), { defaultValue: t("library.error.generic") })
    : preview.kind === "snippet" ? t("playback.soundcloud.snippetRejected")
    : preview.kind === "badDuration" ? t("playback.error.badDuration")
    : preview.kind === "invalid" ? t("playback.soundcloud.invalid")
    : preview.kind === "failed" ? t("playback.soundcloud.previewFailed")
    : mutations.saveSoundCloud.isError ? t(libraryErrorKey(mutations.saveSoundCloud.error), { defaultValue: t("library.error.generic") }) : null;
  return <Modal hideCloseButton phoneSheet closeInHeader maxWidth={tokens.layout.inventory.linkDialog} title={t("library.linkTitle")} onClose={onClose}><form className="flex flex-col gap-4" onSubmit={async e => {
    e.preventDefault(); if (!track || preview.kind !== "ready" || mutations.saveSoundCloud.isPending || creatingFolder) return;
    const duplicate = query.data?.items.some(i => i.trackId === track.trackId);
    try {
      const item = await mutations.saveSoundCloud.mutateAsync({ url: track.url, durationMs: preview.durationMs, folderIds: ids });
      const first = query.data?.folders.find(f => f.id === ids[0])?.name ?? "";
      onSaved(t(duplicate ? "library.duplicate" : ids.length > 1 ? "library.savedSeveral" : ids.length ? "library.savedFolder" : "library.saved", { title: item.title, folder: first, count: ids.length - 1 }));
    } catch { /* Mutation state renders the inline error. */ }
  }}>
    <label className="flex flex-col gap-2">{t("playback.soundcloud.label")}<input type="text" inputMode="url" className="min-h-12 w-full border border-border bg-bg p-3" value={raw} onPaste={event => {
      const url = soundCloudUrl(event.clipboardData.getData("text"));
      if (url) { event.preventDefault(); setRaw(url); mutations.saveSoundCloud.reset(); }
    }} onChange={e => { setRaw(e.target.value); mutations.saveSoundCloud.reset(); }} /></label>
    <p className="text-xs text-text-muted">{t("library.linkHint")}</p><div ref={setHost} aria-hidden="true" />
    {track ? <><SoundCloudCard title={track.title} artist={track.artist} artwork={track.artworkUrl} url={track.url} />{preview.kind === "ready" ? <p>{formatSongTime(preview.durationMs)}</p> : null}</> : null}
    {extracted && (!track || preview.kind === "measuring") && !error ? <p role="status">{t("playback.add.measuring")}</p> : null}
    <FolderPickerTree folders={query.data?.folders ?? []} selectedIds={ids} onChange={setIds} onCreatingChange={setCreatingFolder} initialParentId={folderId} onCreateFolder={body => mutations.createFolder.mutateAsync(body)} disabled={mutations.saveSoundCloud.isPending} />
    {error ? <p role="alert" className="text-danger">{error}</p> : null}
    <div className="flex justify-end gap-2"><button type="button" className={buttonClass("secondary")} onClick={onClose}>{t("library.cancel")}</button><button className={buttonClass("primary")} disabled={!track || preview.kind !== "ready" || mutations.saveSoundCloud.isPending || creatingFolder}>{t("library.save", { count: ids.length })}</button></div>
  </form></Modal>;
}
