import { type ReactNode, type RefObject, useEffect, useId, useLayoutEffect, useRef, useState } from "react";
import { createPortal } from "react-dom";
import { FolderPickerTree, libraryErrorKey, useLibrary, useLibraryMutations } from "@/entities/library";
import type { PlaybackItem } from "@/entities/playback";
import { features } from "@/shared/config/features";
import { useTranslation } from "@/shared/lib/i18n";
import { usePhoneLayout } from "@/shared/lib/media";
import { soundCloudLabels } from "@/shared/lib/soundcloud";
import { buttonClass } from "@/shared/ui/button";
import { Modal } from "@/shared/ui/modal";
import { getTabbables, pushOverlay } from "@/shared/ui/overlay";
import { SoundCloudArtwork, SoundCloudCredit } from "@/shared/ui/soundcloud";
import { showToast } from "@/shared/ui/toast";
import { layer, tokens } from "@/shared/ui/tokens";
import "./library-save.css";

export function SaveToBagButton({ item, currentUserId, compact = false, title, artist }: { item: PlaybackItem; currentUserId: string | undefined; compact?: boolean; title?: string; artist?: string }) {
  const { t } = useTranslation();
  const [open, setOpen] = useState(false);
  const anchor = useRef<HTMLButtonElement>(null);
  if (!features.bagLibrary) return null;
  if (item.source === "UPLOAD") return <span className="shrink-0 text-xs text-text-muted">{t(item.addedBy.userId === currentUserId ? "librarySave.already" : "librarySave.unavailable")}</span>;
  const labels = soundCloudLabels(item.title, item.addedBy.name);
  return <>
    <button ref={anchor} type="button" aria-label={t(compact ? "librarySave.rowLabel" : "librarySave.label", { title: item.title })} aria-haspopup="dialog" aria-expanded={open} onClick={() => setOpen(true)} className="flex min-h-12 min-w-12 shrink-0 items-center justify-center gap-1 rounded-lg border border-border px-2 text-sm text-primary hover:border-primary">
      <svg aria-hidden="true" viewBox="0 0 24 24" className="size-4" fill="none" stroke="currentColor" strokeWidth="2"><path d="M6 3h12v18l-6-4-6 4zM12 7v6M9 10h6" /></svg>{!compact ? t("librarySave.save") : null}
    </button>
    {open ? <SavePicker key={item.itemId} item={item} title={title ?? labels.title} artist={artist ?? labels.artist} anchor={anchor} onClose={() => setOpen(false)} /> : null}
  </>;
}
function SavePicker({ item, title, artist, anchor, onClose }: { item: PlaybackItem; title: string; artist: string; anchor: RefObject<HTMLButtonElement | null>; onClose: () => void }) {
  const { t } = useTranslation();
  const phone = usePhoneLayout() !== "desktop";
  const query = useLibrary();
  const { saveSoundCloud, createFolder } = useLibraryMutations();
  const [ids, setIds] = useState<string[]>([]);
  const [creatingFolder, setCreatingFolder] = useState(false);
  const content = <div className="library-save-content font-sans">
    {!phone ? <p className="text-sm text-text-muted">{t("librarySave.track", { title, artist })}</p> : null}
    <SoundCloudCredit url={item.sourceUrl ?? null} compact />
    <FolderPickerTree folders={query.data?.folders ?? []} selectedIds={ids} onChange={setIds} onCreatingChange={setCreatingFolder} onCreateFolder={body => createFolder.mutateAsync(body)} disabled={saveSoundCloud.isPending} />
    {query.isError || saveSoundCloud.isError ? <p role="alert" className="text-sm text-danger">{t(libraryErrorKey(saveSoundCloud.error ?? query.error))}</p> : null}
    <button type="button" className={buttonClass("primary")} disabled={!query.data || saveSoundCloud.isPending || creatingFolder} onClick={() => { if (creatingFolder || saveSoundCloud.isPending) return; saveSoundCloud.mutate({ url: item.sourceUrl ?? "", durationMs: item.durationMs, folderIds: ids }, { onSuccess: () => {
      const folder = query.data?.folders.find(f => f.id === ids[0])?.name ?? "";
      showToast(t(ids.length > 1 ? "library.savedSeveral" : ids.length ? "library.savedFolder" : "library.saved", { title, folder, count: ids.length - 1 }));
      onClose();
    } }); }}>{t("librarySave.save")}</button>
  </div>;
  return phone ? <Modal phoneSheet closeInHeader title={t("librarySave.pickTitle")} headerDetail={{ leading: <div data-save-track-cover className="shrink-0" style={{ width: tokens.target.windowControl, height: tokens.target.windowControl }}><SoundCloudArtwork url={item.thumbnailUrl} className="size-full" /></div>, subtitle: t("librarySave.track", { title, artist }), handle: true }} onClose={onClose}>{content}</Modal> : <SavePopover anchor={anchor} onClose={onClose}>{content}</SavePopover>;
}
/** Use the shared overlay stack so focus/Escape and nested phone-sheet ownership agree. */
function SavePopover({ anchor, onClose, children }: { anchor: RefObject<HTMLButtonElement | null>; onClose: () => void; children: ReactNode }) {
  const { t } = useTranslation();
  const titleId = useId();
  const panel = useRef<HTMLDivElement>(null);
  const [container] = useState(() => document.createElement("div"));
  const close = useRef(onClose); close.current = onClose;
  const [position, setPosition] = useState({ top: 0, left: 0 });
  useLayoutEffect(() => {
    const update = () => {
      const rect = anchor.current?.getBoundingClientRect(); const box = panel.current?.getBoundingClientRect();
      if (rect && box) setPosition({ left: Math.max(0, Math.min(rect.right - box.width, window.innerWidth - box.width)), top: Math.max(0, Math.min(rect.bottom, window.innerHeight - box.height)) });
    };
    update(); const observer = typeof ResizeObserver === "undefined" ? null : new ResizeObserver(update); if (panel.current) observer?.observe(panel.current);
    window.addEventListener("resize", update); window.addEventListener("scroll", update, true);
    return () => { observer?.disconnect(); window.removeEventListener("resize", update); window.removeEventListener("scroll", update, true); };
  }, [anchor]);
  useEffect(() => {
    document.body.appendChild(container);
    return pushOverlay({ container, panel: panel.current!, baseLayer: layer.panel, returnFocus: anchor.current, onClose: () => close.current(), initialFocus: () => getTabbables(panel.current!)[0] ?? panel.current });
  }, [anchor, container]);
  return createPortal(<div data-testid="save-picker-backdrop" className="fixed inset-0" onMouseDown={event => { if (event.target === event.currentTarget) close.current(); }}>
    <div ref={panel} role="dialog" aria-modal="true" aria-labelledby={titleId} tabIndex={-1} className="fixed flex max-h-full flex-col gap-3 overflow-y-auto rounded-lg border border-primary bg-surface-raised p-4 font-sans text-text shadow-lg" style={{ ...position, width: tokens.layout.width.drawer }}>
      <h2 id={titleId} className="text-sm font-semibold">{t("librarySave.pickTitle")}</h2>{children}
    </div>
  </div>, container);
}
