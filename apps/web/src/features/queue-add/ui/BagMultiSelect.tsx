import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { useEffect, useRef, useState, type CSSProperties } from "react";
import { Link } from "react-router";
import { FolderDrillDown, FolderTree, libraryErrorKey, selectLibraryItems, useLibrary, type LibraryItem } from "@/entities/library";
import { playbackErrorKey, usePlaybackState } from "@/entities/playback";
import { myUploadsQueryOptions } from "@/entities/upload";
import { libraryApi, type BatchSkipReason, type EnqueueBatchResult } from "@/shared/api/library";
import { playlistApi, playlistQueryKey } from "@/shared/api/playback";
import { features } from "@/shared/config/features";
import { routePaths } from "@/shared/config/routes";
import { useTranslation } from "@/shared/lib/i18n";
import { usePhoneLayout } from "@/shared/lib/media";
import { formatSongTime } from "@/shared/lib/playback";
import { recordClientEvent } from "@/shared/lib/telemetry";
import { SoundCloudCredit } from "@/shared/ui/soundcloud";
import { tokens } from "@/shared/ui/tokens";
import { useUploadPerform } from "./UploadPerform";
import type { RenderUploadForm } from "./QueueAddDialog";

type MembershipRevision = bigint | number | null;
const newerMembership = (current: MembershipRevision, addedAt: MembershipRevision) => current !== null && (addedAt === null || current > addedAt);
const sourceKey = (source: string, ref: string | null | undefined) => `${source}:${ref}`;
const keyOf = (item: LibraryItem) => sourceKey(item.source, item.source === "UPLOAD" ? item.uploadId : item.trackId);
const reasonKey: Record<BatchSkipReason, "playback.multiAdd.already" | "playback.error.queueFull" | "library.unplayable" | "library.error.LIB-001" | "playback.soundcloud.unavailable" | "playback.error.generic"> = {
  DUPLICATE: "playback.multiAdd.already", QUEUE_FULL: "playback.error.queueFull", UNPLAYABLE: "library.unplayable", NOT_FOUND: "library.error.LIB-001", UNAVAILABLE: "playback.soundcloud.unavailable", FAILED: "playback.error.generic",
};

/** Shared by queue and playlist dialogs: selection belongs to the bag, not the visible folder. */
export function BagMultiSelect({ studioId, target, onClose, renderUploadForm, uploading = false, onUploadingChange }: {
  studioId: string; target: "QUEUE" | "PLAYLIST"; onClose: () => void;
  renderUploadForm?: RenderUploadForm; uploading?: boolean; onUploadingChange?: (value: boolean) => void;
}) {
  const { t } = useTranslation();
  const client = useQueryClient();
  const query = useLibrary();
  const phone = usePhoneLayout() !== "desktop";
  const playback = usePlaybackState(s => s.state);
  const playlist = useQuery({ queryKey: playlistQueryKey(studioId), queryFn: ({ signal }) => playlistApi.get(studioId, signal), enabled: target === "PLAYLIST" });
  const [folderId, setFolderId] = useState<string | null>(null);
  const [search, setSearch] = useState("");
  const [selection, setSelection] = useState<Set<string>>(new Set());
  // Optimistic only until a later authoritative snapshot arrives, even if it omits the source.
  const revision: MembershipRevision = target === "QUEUE"
    ? playback?.channelId === `studio:${studioId}` ? playback.version : null
    : playlist.isSuccess ? playlist.dataUpdatedAt : null;
  const [done, setDone] = useState<Map<string, MembershipRevision>>(new Map());
  useEffect(() => {
    setDone(old => {
      const next = new Map([...old].filter(([, addedAt]) => !newerMembership(revision, addedAt)));
      return next.size === old.size ? old : next;
    });
  }, [revision]);
  const [result, setResult] = useState<EnqueueBatchResult | null>(null);
  const [problem, setProblem] = useState<string | null>(null);
  const busy = useRef(false);
  const perform = useUploadPerform();
  const folders = query.data?.folders ?? [];
  const items = query.data?.items ?? [];
  const uploads = useQuery({ ...myUploadsQueryOptions(), enabled: items.some(item => item.source === "UPLOAD" && item.hasCover) });
  const selectedId = folders.some(f => f.id === folderId) ? folderId : null;
  const shown = selectLibraryItems(items, search.trim() ? null : selectedId, search);
  const existing = new Set<string>();
  if (target === "PLAYLIST") for (const item of playlist.data?.items ?? []) existing.add(sourceKey(item.source, item.sourceRef));
  if (target === "QUEUE" && playback?.channelId === `studio:${studioId}`) {
    for (const item of playback.upcoming) existing.add(sourceKey(item.source, item.sourceRef));
    // TODO(P1): replace the defensive narrow type after the coordinator rebases the playback fields.
    const now = playback.nowPlaying as (NonNullable<typeof playback.nowPlaying> & { fromPlaylist?: boolean }) | null;
    if (now && !now.fromPlaylist) existing.add(sourceKey(now.item.source, now.item.sourceRef));
  }
  for (const item of items) if (done.has(item.id) && !newerMembership(revision, done.get(item.id)!)) existing.add(keyOf(item));
  const already = (item: LibraryItem) => existing.has(keyOf(item));
  const blocked = (item: LibraryItem) => !item.playable || already(item) || (target === "PLAYLIST" && !playlist.isSuccess);
  const ids = [...selection].filter(id => { const item = items.find(item => item.id === id); return item && !blocked(item); });
  const single = useMutation({ mutationFn: (id: string) => libraryApi.enqueue(id, { studioId, perform: true }), onSuccess: onClose, onError: error => setProblem(t(libraryErrorKey(error))) });
  const batch = useMutation({
    mutationFn: (itemIds: string[]) => libraryApi.enqueueBatch({ studioId, target, itemIds }),
    onSuccess: outcome => {
      setResult(outcome);
      setDone(old => new Map([...old, ...outcome.added.map(item => [item.itemId, revision] as const)]));
      setSelection(new Set(outcome.skipped.map(item => item.itemId)));
      if (target === "PLAYLIST") void client.invalidateQueries({ queryKey: playlistQueryKey(studioId) });
      if (outcome.skipped.length === 0) onClose();
    },
    onError: error => setProblem(t(libraryErrorKey(error))),
  });
  const pending = batch.isPending || single.isPending || perform.calibrating;
  const toggle = (item: LibraryItem) => {
    if (blocked(item) || pending) return;
    setSelection(old => { const next = new Set(old); if (next.has(item.id)) next.delete(item.id); else if (ids.length < 50) next.add(item.id); return next; });
  };
  const submit = async () => {
    if (busy.current || pending || ids.length === 0) return;
    busy.current = true; setProblem(null); setResult(null);
    try { await batch.mutateAsync(ids); } catch { /* Local mutation error is rendered inline. */ } finally { busy.current = false; }
  };
  const addPerform = async (item: LibraryItem) => {
    if (busy.current || pending || blocked(item) || perform.performUnavailable || !perform.calibration) return;
    busy.current = true; setProblem(null); perform.setCalibrationFailed(false);
    try {
      if (perform.calibration.getLatency() === null) {
        perform.setCalibrating(true);
        const saved = await perform.calibration.open();
        if (!saved || perform.calibration.getLatency() === null) return;
      }
      perform.setCalibrating(false);
      await single.mutateAsync(item.id).catch(() => { /* The mutation displays the API error. */ });
    } catch {
      recordClientEvent("perform_calibration_open_failed"); perform.setCalibrationFailed(true); setProblem(t("perform.add.calibrationFailed"));
    } finally { perform.setCalibrating(false); busy.current = false; }
  };
  const select = (id: string | null) => { setFolderId(id); setSearch(""); };
  if (target === "QUEUE" && uploading && renderUploadForm) return <>{renderUploadForm({ onCancel: () => onUploadingChange?.(false), onUploaded: () => { onUploadingChange?.(false); select(null); } })}</>;
  const reasons = [...new Set(result?.skipped.map(item => item.reason) ?? [])];
  return <div data-queue-bag-content data-bag-multi className="flex min-h-0 flex-col gap-3">
    <div className="queue-bag-layout" style={{ "--queue-bag-height": tokens.layout.window.height } as CSSProperties}>
      <aside className="queue-bag-folders">{phone ? <FolderDrillDown folders={folders} items={items} selectedId={selectedId} onSelect={select} /> : <FolderTree folders={folders} items={items} selectedId={selectedId} onSelect={select} />}</aside>
      <div className="flex min-h-0 min-w-0 flex-col gap-3">
        <input type="search" aria-label={t("library.search")} placeholder={t("library.search")} value={search} onChange={e => setSearch(e.target.value)} className="min-h-12 w-full rounded-lg border border-border bg-bg px-3 text-sm text-text" />
        {query.isPending ? <p className="text-sm text-text-muted">{t("playback.add.uploadsLoading")}</p> : query.isError ? <p role="alert" className="text-sm text-danger">{t(libraryErrorKey(query.error))}</p> : items.length === 0 ? <p className="text-sm text-text-muted">{t("playback.add.bagEmpty")}</p> : shown.length === 0 ? <p className="text-sm text-text-muted">{t("library.empty")}</p> : <ul className="queue-bag-songs" aria-label={t("library.songs")}>
          {shown.map(item => {
            const disabled = blocked(item);
            const artwork = item.artworkUrl ?? (item.hasCover ? uploads.data?.items.find(upload => upload.id === item.uploadId)?.coverUrl : null);
            return <li key={item.id} data-bag-pick-row className={`queue-bag-row ${disabled ? "opacity-60" : "hover:bg-surface"} ${ids.includes(item.id) ? "bg-surface" : ""}`}
              onClick={event => { if (!(event.target as HTMLElement).closest("button, a, input, label")) toggle(item); }}>
              <label data-upload-title className="flex min-h-12 min-w-0 flex-1 cursor-pointer items-center gap-3">
                <input type="checkbox" aria-label={item.title} checked={ids.includes(item.id)} disabled={disabled || pending || (!ids.includes(item.id) && ids.length >= 50)} onChange={() => toggle(item)} className="size-5 shrink-0 accent-primary" />
                {artwork ? <img data-bag-artwork className="size-10 shrink-0 rounded-lg object-cover" src={artwork} alt="" /> : <span data-bag-artwork aria-hidden="true" className="flex size-10 shrink-0 items-center justify-center rounded-lg bg-bg text-text-muted"><svg viewBox="0 0 32 32" width="28" height="28"><circle cx="16" cy="16" r="14" fill="none" stroke="currentColor" /><circle cx="16" cy="16" r="5" fill="currentColor" /></svg></span>}
                <span className="min-w-0"><span className="block truncate text-sm text-text" title={item.title}>{item.title}</span><span className="block text-xs text-text-muted">{item.artist ?? t("library.myUpload")} · {formatSongTime(item.durationMs)}</span>{!item.playable ? <span className="block text-xs text-danger">{t("library.unplayable")}</span> : null}</span>
              </label>
              {already(item) ? <span className="text-xs text-live">{t("playback.multiAdd.already")}</span> : null}
              {item.source === "SOUNDCLOUD" && item.url ? <SoundCloudCredit url={item.url} compact /> : null}
              {target === "QUEUE" && features.perform && item.source === "UPLOAD" ? <div data-bag-perform className="flex flex-col"><button type="button" disabled={disabled || pending || perform.performUnavailable} onClick={() => void addPerform(item)} className="min-h-12 rounded-lg border border-border px-3 text-sm text-primary disabled:opacity-60">{t("playback.multiAdd.perform")}</button>{perform.performUnavailable ? <span className="text-xs text-text-muted">{t("perform.phoneOnly")}</span> : null}</div> : null}
            </li>;
          })}
        </ul>}
        {playlist.isError && target === "PLAYLIST" ? <p role="alert" className="text-sm text-danger">{t(playbackErrorKey(playlist.error))}</p> : null}
        {target === "QUEUE" ? renderUploadForm ? <button type="button" className="min-h-12 self-start rounded-lg border border-dashed border-border px-3 text-sm text-text" disabled={pending} onClick={() => onUploadingChange?.(true)}>{t("playback.add.newUpload")}</button> : <Link to={`${routePaths.settings}#my-uploads`} className="min-h-12 self-start text-sm text-primary underline">{t("playback.add.newUpload")}</Link> : null}
      </div>
    </div>
    {problem ? <p role="alert" className="text-sm text-danger">{problem}</p> : null}
    {reasons.length ? <div role="status" className="text-sm text-warm">{reasons.map(reason => <p key={reason}>{reason === "QUEUE_FULL" && target === "QUEUE" ? t("playback.multiAdd.partialCap", { count: result?.added.length ?? 0 }) : t(reasonKey[reason])}</p>)}</div> : null}
    <div data-bag-selection-bar className="sticky bottom-0 flex shrink-0 flex-wrap items-center gap-3 border-t border-border bg-surface-raised py-3">
      <span aria-live="polite" aria-atomic="true" className="text-sm text-text">{t("playback.multiAdd.selected", { count: ids.length })}</span>
      <button type="button" disabled={pending || ids.length === 0} onClick={() => setSelection(new Set())} className="ml-auto min-h-12 rounded-lg border border-border px-3 text-sm text-text disabled:opacity-60">{t("playback.multiAdd.clear")}</button>
      <button type="button" disabled={pending || ids.length === 0} onClick={() => void submit()} className="min-h-12 rounded-lg bg-primary px-4 text-sm font-semibold text-bg disabled:opacity-60">{t(pending ? "playback.add.pending" : "playback.multiAdd.submit", { count: ids.length })}</button>
    </div>
    <p className="border-t border-border pt-3 text-xs text-text-muted">{t(target === "QUEUE" ? "playback.multiAdd.queueHint" : "playback.multiAdd.playlistHint")}</p>
  </div>;
}
