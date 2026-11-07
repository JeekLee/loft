import { useQuery, useQueryClient } from "@tanstack/react-query";
import { useRef, useState, type CSSProperties } from "react";
import { Link } from "react-router";
import { FolderDrillDown, FolderTree, libraryErrorKey, libraryQueryKey, selectLibraryItems, useLibrary, useLibraryMutations, type LibraryItem } from "@/entities/library";
import { myUploadsQueryOptions } from "@/entities/upload";
import { playbackErrorKey } from "@/entities/playback";
import { isApiError } from "@/shared/api/http";
import { features } from "@/shared/config/features";
import { routePaths } from "@/shared/config/routes";
import { useTranslation } from "@/shared/lib/i18n";
import { usePhoneLayout } from "@/shared/lib/media";
import { formatSongTime } from "@/shared/lib/playback";
import { tokens } from "@/shared/ui/tokens";
import { SoundCloudCredit } from "@/shared/ui/soundcloud";
import type { RenderUploadForm } from "./QueueAddDialog";
import { UploadPerform, useUploadPerform } from "./UploadPerform";

type RowState = { pending?: boolean; done?: boolean; error?: ReturnType<typeof libraryErrorKey> | ReturnType<typeof playbackErrorKey>; unplayable?: boolean };
export function BagTab({ studioId, renderUploadForm }: { studioId: string; renderUploadForm?: RenderUploadForm }) {
  const { t } = useTranslation();
  const query = useLibrary();
  const { enqueue } = useLibraryMutations();
  const client = useQueryClient();
  const phone = usePhoneLayout() !== "desktop";
  const [folderId, setFolderId] = useState<string | null>(null);
  const [search, setSearch] = useState("");
  const [rows, setRows] = useState<Record<string, RowState>>({});
  const inFlight = useRef(new Set<string>());
  const [uploading, setUploading] = useState(false);
  const [uploaded, setUploaded] = useState(false);
  const perform = useUploadPerform();
  const folders = query.data?.folders ?? [];
  const items = query.data?.items ?? [];
  const uploads = useQuery({ ...myUploadsQueryOptions(), enabled: items.some(item => item.source === "UPLOAD" && item.hasCover) });
  const selectedId = folders.some(f => f.id === folderId) ? folderId : null;
  const shown = selectLibraryItems(items, search.trim() ? null : selectedId, search);
  const select = (id: string | null) => { setFolderId(id); setSearch(""); };
  const put = async (item: LibraryItem) => {
    if (inFlight.current.has(item.id) || rows[item.id]?.done || !item.playable || rows[item.id]?.unplayable) return;
    inFlight.current.add(item.id);
    setRows(old => ({ ...old, [item.id]: { pending: true } }));
    try {
      await enqueue.mutateAsync({ id: item.id, studioId, ...(features.perform && !perform.performUnavailable && perform.performId === item.uploadId && item.lyricsKind === "LRC" ? { perform: true } : {}) });
      setRows(old => ({ ...old, [item.id]: { done: true } }));
    } catch (error) {
      const library = isApiError(error) && error.code?.startsWith("LIB-");
      setRows(old => ({ ...old, [item.id]: { error: library ? libraryErrorKey(error) : playbackErrorKey(error), unplayable: isApiError(error) && (error.code === "PLY-014" || error.code === "LIB-009") } }));
    } finally { inFlight.current.delete(item.id); }
  };
  if (uploading && renderUploadForm) return <>{renderUploadForm({ onCancel: () => setUploading(false), onUploaded: () => { setUploading(false); setUploaded(true); select(null); void client.invalidateQueries({ queryKey: libraryQueryKey }); } })}</>;
  return <div data-queue-bag-content className="flex flex-col gap-3">
    <div className="queue-bag-layout" style={{ "--queue-bag-height": tokens.layout.window.height } as CSSProperties}>
      <aside className="queue-bag-folders">{phone ? <FolderDrillDown folders={folders} items={items} selectedId={selectedId} onSelect={select} /> : <FolderTree folders={folders} items={items} selectedId={selectedId} onSelect={select} />}</aside>
      <div className="flex min-w-0 flex-col gap-3">
        <input type="search" aria-label={t("library.search")} placeholder={t("library.search")} value={search} onChange={e => setSearch(e.target.value)} className="min-h-12 w-full rounded-lg border border-border bg-bg px-3 text-sm text-text" />
        {query.isPending ? <p className="text-sm text-text-muted">{t("playback.add.uploadsLoading")}</p> : query.isError ? <p role="alert" className="text-sm text-danger">{t(libraryErrorKey(query.error))}</p> : items.length === 0 ? <p className="text-sm text-text-muted">{t("playback.add.bagEmpty")}</p> : shown.length === 0 ? <p className="text-sm text-text-muted">{t("library.empty")}</p> : <ul className="queue-bag-songs" aria-label={t("library.songs")}>
          {shown.map(item => {
            const state = rows[item.id] ?? {};
            const playable = item.playable && !state.unplayable;
            const artwork = item.artworkUrl ?? (item.hasCover ? uploads.data?.items.find(upload => upload.id === item.uploadId)?.coverUrl : null);
            return <li key={item.id} data-upload-row className={`queue-bag-row ${playable ? "" : "opacity-60"}`}>
              <div data-upload-title className="flex min-w-0 flex-1 items-center gap-3">
                {artwork ? <img className="size-10 shrink-0 rounded-lg object-cover" src={artwork} alt="" /> : <span className="flex size-10 shrink-0 items-center justify-center rounded-lg bg-surface text-text-muted" aria-label={t("library.cover")}><svg aria-hidden="true" viewBox="0 0 32 32" width="28" height="28"><circle cx="16" cy="16" r="14" fill="none" stroke="currentColor" /><circle cx="16" cy="16" r="5" fill="currentColor" /></svg></span>}
                <div className="min-w-0"><p className="truncate text-sm text-text" title={item.title}>{item.title}</p><div className="flex flex-wrap items-center gap-1 text-xs text-text-muted"><span>{item.artist ?? t("library.myUpload")}</span><span aria-hidden="true">·</span>{item.source === "SOUNDCLOUD" && item.url ? <SoundCloudCredit url={item.url} compact /> : <span>{t("library.mp3")}</span>}<span aria-hidden="true">·</span><span>{formatSongTime(item.durationMs)}</span></div>{!playable ? <p className="text-xs text-danger">{t("library.unplayable")}</p> : null}</div>
              </div>
              {item.source === "UPLOAD" ? <UploadPerform upload={{ id: item.uploadId ?? item.id, title: item.title, lyricsKind: item.lyricsKind }} pending={!!state.pending || !!state.done || !playable} state={perform} /> : null}
              <button data-upload-add type="button" aria-label={state.done ? t("playback.add.bagDone") : t("playback.add.bagAdd", { title: item.title })} disabled={!playable || state.pending || state.done || perform.calibrating} onClick={() => void put(item)} className={`min-h-12 shrink-0 rounded-lg border border-border px-3 text-sm disabled:opacity-60 ${state.done ? "text-live" : "bg-primary text-bg"}`}>{t(state.done ? "playback.add.bagDone" : "playback.add.bagSubmit")}</button>
              {state.error ? <p role="alert" className="queue-bag-error text-sm text-danger">{t(state.error)}</p> : null}
            </li>;
          })}
        </ul>}
        {perform.calibrationFailed ? <p role="alert" className="text-sm text-danger">{t("perform.add.calibrationFailed")}</p> : null}
        {uploaded ? <p role="status" className="text-sm text-live">{t("playback.add.newUploadDone")}</p> : null}
        {renderUploadForm ? <button type="button" className="min-h-12 self-start rounded-lg border border-dashed border-border px-3 text-sm text-text" onClick={() => { setUploaded(false); setUploading(true); }}>{t("playback.add.newUpload")}</button> : <Link to={`${routePaths.settings}#my-uploads`} className="min-h-12 self-start text-sm text-primary underline">{t("playback.add.newUpload")}</Link>}
      </div>
    </div>
    <p className="border-t border-border pt-3 text-xs text-text-muted">{t(phone ? "playback.add.bagPhoneHint" : "playback.add.bagHint")}</p>
  </div>;
}
