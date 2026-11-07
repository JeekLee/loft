import { useState, type CSSProperties } from "react";
import { useQueryClient } from "@tanstack/react-query";
import { FolderTree, FolderDrillDown, FolderPickerTree, folderPath, moveTargets, selectLibraryItems, libraryErrorKey, libraryQueryKey, useLibrary, useLibraryMutations, type LibraryFolder, type LibraryItem } from "@/entities/library";
import { useMyUploads, type Upload } from "@/entities/upload";
import { LibraryLinkDialog } from "@/features/library-add";
import { loadSoundCloudApi } from "@/features/playback-player";
import { DeleteUploadDialog, EditUploadDialog, formatMegabytes } from "@/features/my-uploads";
import { useTranslation } from "@/shared/lib/i18n";
import { usePhoneLayout } from "@/shared/lib/media";
import { formatSongTime } from "@/shared/lib/playback";
import { SoundCloudCredit } from "@/shared/ui/soundcloud";
import { Modal } from "@/shared/ui/modal";
import { buttonClass } from "@/shared/ui/button";
import { tokens } from "@/shared/ui/tokens";
import { LibraryUploadDialog } from "./LibraryUploadDialog";
import "./library-songs.css";

const FOLDER_ACTIONS = ["rename", "move", "deleteFolder"] as const;
type Dialog = { kind: "organize" | "deleteItem"; item: LibraryItem } | { kind: "create" | "rename" | "move" | "deleteFolder"; folder: LibraryFolder | null } | { kind: "edit" | "deleteUpload"; upload: Upload } | { kind: "link" | "upload" };
const vars = { "--bag-border": tokens.color.border.DEFAULT, "--bag-bg": tokens.color.bg, "--bag-muted": tokens.color.text.muted, "--bag-primary": tokens.color.primary.DEFAULT, "--bag-detail": tokens.layout.inventory.detail, "--bag-cover": tokens.layout.inventory.cover, "--bag-gap": tokens.spacing[4], "--bag-target": tokens.target.windowControl, "--color-primary": tokens.color.primary.DEFAULT, "--color-surface-raised": tokens.color.surface.raised } as CSSProperties;
export function LibrarySongs() {
  const { t } = useTranslation(); const query = useLibrary(); const uploads = useMyUploads(); const client = useQueryClient(); const mutations = useLibraryMutations();
  const phone = usePhoneLayout() !== "desktop";
  const [folderId, setFolderId] = useState<string | null>(null), [selectedId, setSelectedId] = useState<string | null>(null), [search, setSearch] = useState("");
  const [dialog, setDialog] = useState<Dialog | null>(null), [menu, setMenu] = useState(false), [status, setStatus] = useState("");
  const [phoneOrganize, setPhoneOrganize] = useState(false), [phoneDelete, setPhoneDelete] = useState(false);
  const [problem, setProblem] = useState<unknown>(null), [folderMenu, setFolderMenu] = useState<string | null>(null), [songMenu, setSongMenu] = useState<LibraryItem | null>(null);
  const data = query.data; const folders = data?.folders ?? []; const allItems = data?.items ?? [];
  const currentId = folders.some(f => f.id === folderId) ? folderId : null;
  const items = selectLibraryItems(allItems, currentId, search); const selected = items.find(i => i.id === selectedId) ?? items[0];
  const phoneUpload = uploads.data?.items.find(u => u.id === songMenu?.uploadId);
  const path = [t("library.all"), ...folderPath(folders, currentId).map(f => f.name)].join(" / ");
  const act = async (work: () => Promise<unknown>, close = false) => { setProblem(null); try { await work(); if (close) setDialog(null); } catch (error) { setProblem(error); } };
  const selectFolder = (id: string | null) => { setFolderId(id); setSelectedId(null); setSearch(""); setFolderMenu(null); setSongMenu(null); };
  const open = (next: Dialog) => { setProblem(null); setDialog(next); setFolderMenu(null); };
  const remove = (item: LibraryItem) => {
    if (phone && !currentId) { setPhoneDelete(true); return; }
    setSongMenu(null);
    if (currentId) void act(() => mutations.removeFromFolder.mutateAsync({ id: item.id, folderId: currentId }));
    else if (item.source === "UPLOAD") { const upload = uploads.data?.items.find(u => u.id === item.uploadId); if (upload) open({ kind: "deleteUpload", upload }); }
    else open({ kind: "deleteItem", item });
  };
  const folderActions = (folder: LibraryFolder) => <div className="bag-menu-host"><button type="button" aria-label={t("library.more", { title: folder.name })} aria-expanded={folderMenu === folder.id} onClick={() => setFolderMenu(folderMenu === folder.id ? null : folder.id)}><svg aria-hidden="true" viewBox="0 0 24 24" width="20" height="20"><circle cx="5" cy="12" r="2" fill="currentColor" /><circle cx="12" cy="12" r="2" fill="currentColor" /><circle cx="19" cy="12" r="2" fill="currentColor" /></svg></button>{folderMenu === folder.id ? <div className="bag-menu">
    {FOLDER_ACTIONS.map(kind => <button type="button" key={kind} onClick={() => open({ kind, folder })}>{t(`library.${kind}`)}</button>)}
  </div> : null}</div>;
  const itemActions = (item: LibraryItem) => <div className="flex flex-col gap-2">
    <button type="button" className={buttonClass("secondary")} onClick={() => { if (phone) setPhoneOrganize(true); else open({ kind: "organize", item }); }}>{t("library.organize")}</button>
    {item.source === "UPLOAD" ? <button type="button" className={buttonClass("secondary")} onClick={() => { const upload = uploads.data?.items.find(u => u.id === item.uploadId); if (upload) open({ kind: "edit", upload }); }}>{t("inventory.edit")}</button> : null}
    <button type="button" className={buttonClass("danger")} onClick={() => remove(item)}>{t(currentId ? "library.removeFromFolder" : "library.deleteItem")}</button>
  </div>;

  const mb = (bytes: number) => formatMegabytes(bytes).replace("MB", "").trim();
  const used = uploads.data?.usedBytes ?? 0, limit = uploads.data?.limitBytes ?? 200 * 1024 * 1024;
  const addMenu = <div className="bag-menu-host"><button className={buttonClass("primary")} type="button" aria-expanded={menu} onClick={() => setMenu(!menu)}>{t("library.add")}</button>{menu ? <div className="bag-menu"><button type="button" onClick={() => { setMenu(false); open({ kind: "link" }); }}>{t("library.addLink")}</button><button type="button" onClick={() => { setMenu(false); open({ kind: "upload" }); }}>{t("library.addUpload", { remaining: mb(Math.max(0, limit - used)) })}</button></div> : null}</div>;
  return <div className="bag-library" style={vars}>
    <header className="bag-header"><div className="bag-desktop-title"><h3 className="text-xl font-semibold">{t("inventory.songs")}</h3><p className="text-sm text-text-muted">{t("library.subtitle")}</p></div>
      <p className="text-xs text-text-muted">{t("library.capacity", { count: allItems.length, used: mb(used), limit: mb(limit) })}</p>
    </header>
    <p role="status" className={status ? "text-sm text-live" : "sr-only"}>{status}</p>
    {query.isPending ? <p>{t("upload.loading")}</p> : query.isError ? <p role="alert">{t("library.error.generic")}</p> : <div className="bag-columns">
      {!phone ? <aside className="bag-folders"><button type="button" className={buttonClass("secondary")} onClick={() => open({ kind: "create", folder: folders.find(f => f.id === currentId) ?? null })}>{t("library.newFolder")}</button><FolderTree folders={folders} items={allItems} selectedId={currentId} onSelect={selectFolder} renderActions={folderActions} /><p className="text-xs text-text-muted">{t("library.folderHint")}</p></aside> : null}
      <section className="bag-list" aria-label={t("library.songs")}>
        {phone ? <><FolderDrillDown folders={folders} items={allItems} selectedId={currentId} onSelect={selectFolder} renderActions={folderActions} breadcrumbAction={addMenu} /><button type="button" className="text-sm text-text-muted" onClick={() => open({ kind: "create", folder: folders.find(f => f.id === currentId) ?? null })}>{t("library.newFolder")}</button></> : null}
        <div className="bag-list-toolbar"><span className="bag-desktop-path">{t("library.pathCount", { path, count: items.length })}</span><input aria-label={t("library.search")} placeholder={t("library.search")} value={search} onChange={e => setSearch(e.target.value)} />{!phone ? addMenu : null}</div>

        {!items.length ? <p className="p-4 text-sm text-text-muted">{t("library.empty")}</p> : null}
        <ul className="bag-song-list">{items.map(item => <li key={item.id} className={`bag-song${selected?.id === item.id ? " bag-song-selected" : ""}${!item.playable ? " bag-unplayable" : ""}`}>
          <button type="button" className="bag-song-select" aria-pressed={selected?.id === item.id} onClick={() => setSelectedId(item.id)}><LibraryCover item={item} uploads={uploads.data?.items} /><span className="bag-song-text"><strong>{item.title}</strong><span>{item.playable ? item.artist ?? t("library.myUpload") : t("library.unplayable")}</span></span></button>
          <div className="bag-song-source">{item.source === "SOUNDCLOUD" && item.url ? <SoundCloudCredit url={item.url} compact /> : <span>{t("library.mp3")}</span>}</div>
          <span className="bag-song-duration">{formatSongTime(item.durationMs)}</span>
          {phone ? <div className="bag-menu-host"><button type="button" aria-label={t("library.more", { title: item.title })} aria-expanded={songMenu?.id === item.id} onClick={() => { setPhoneOrganize(false); setPhoneDelete(false); setSongMenu(songMenu?.id === item.id ? null : item); }}><svg aria-hidden="true" viewBox="0 0 24 24" width="20" height="20"><circle cx="5" cy="12" r="2" fill="currentColor" /><circle cx="12" cy="12" r="2" fill="currentColor" /><circle cx="19" cy="12" r="2" fill="currentColor" /></svg></button></div> : null}
        </li>)}</ul>
      </section>
      {!phone && selected ? <section className="bag-detail" aria-label={t("inventory.selected")}><LibraryCover item={selected} uploads={uploads.data?.items} /><h3 className="text-lg font-semibold">{selected.title}</h3><p className="text-sm text-text-muted">{selected.artist ?? t("library.myUpload")} · {formatSongTime(selected.durationMs)}</p>{selected.source === "SOUNDCLOUD" && selected.url ? <SoundCloudCredit url={selected.url} label={t("library.soundcloudView")} /> : null}<p className="text-xs text-text-muted">{t("library.inFolders")}</p><div className="flex flex-wrap gap-2">{selected.folderIds.map(id => <button key={id} type="button" className="bag-chip" onClick={() => selectFolder(id)}>{folderPath(folders, id).map(f => f.name).join(" / ")}</button>)}</div>{itemActions(selected)}</section> : null}
    </div>}
    {problem && !dialog ? <p role="alert" className="text-danger">{t(libraryErrorKey(problem), { defaultValue: t("library.error.generic") })}</p> : null}
    {songMenu ? <Modal hideCloseButton={phoneDelete && songMenu.source === "UPLOAD" && !!phoneUpload} phoneSheet title={phoneDelete ? t("library.deleteItem") : phoneOrganize ? t("library.organize") : songMenu.title} onClose={() => setSongMenu(null)}>
      {phoneDelete ? songMenu.source === "UPLOAD" ? phoneUpload ? <DeleteUploadDialog inline upload={phoneUpload} onClose={() => setPhoneDelete(false)} onDeleted={() => { setSongMenu(null); void client.invalidateQueries({ queryKey: libraryQueryKey }); }} /> : <p role="alert">{t("upload.loadFailed")}</p> : <><p>{t("library.deleteConfirm", { title: songMenu.title })}</p><button type="button" className={buttonClass("danger")} disabled={mutations.deleteItem.isPending} onClick={() => void act(async () => { await mutations.deleteItem.mutateAsync(songMenu.id); setSongMenu(null); })}>{t("library.deleteItem")}</button></> : phoneOrganize ? <FolderOrganizationForm item={songMenu} folderId={currentId} onClose={() => setSongMenu(null)} /> : <>{songMenu.source === "SOUNDCLOUD" && songMenu.url ? <SoundCloudCredit url={songMenu.url} compact /> : null}{itemActions(songMenu)}</>}
      {problem ? <p role="alert" className="text-danger">{t(libraryErrorKey(problem))}</p> : null}
    </Modal> : null}
    {dialog?.kind === "link" ? <LibraryLinkDialog folderId={currentId} loadApi={loadSoundCloudApi} onClose={() => setDialog(null)} onSaved={message => { setDialog(null); setStatus(message); }} /> : null}
    {dialog?.kind === "upload" ? <LibraryUploadDialog folderId={currentId} onClose={() => setDialog(null)} onUploaded={upload => { setDialog(null); setStatus(t("upload.form.done", { title: upload.title })); }} /> : null}
    {dialog?.kind === "organize" ? <OrganizeDialog item={dialog.item} folderId={currentId} onClose={() => setDialog(null)} /> : null}
    {dialog && ["create", "rename", "move", "deleteFolder"].includes(dialog.kind) && "folder" in dialog ? <FolderDialog kind={dialog.kind} folder={dialog.folder} onClose={() => setDialog(null)} /> : null}
    {dialog?.kind === "deleteItem" ? <Modal phoneSheet title={t("library.deleteItem")} onClose={() => setDialog(null)}><p>{t("library.deleteConfirm", { title: dialog.item.title })}</p><button type="button" className={buttonClass("danger")} disabled={mutations.deleteItem.isPending} onClick={() => void act(() => mutations.deleteItem.mutateAsync(dialog.item.id), true)}>{t("library.deleteItem")}</button>{problem ? <p role="alert">{t(libraryErrorKey(problem))}</p> : null}</Modal> : null}
    {dialog?.kind === "edit" ? <EditUploadDialog upload={dialog.upload} onClose={() => setDialog(null)} onSaved={() => setDialog(null)} /> : null}
    {dialog?.kind === "deleteUpload" ? <DeleteUploadDialog upload={dialog.upload} onClose={() => setDialog(null)} onDeleted={() => { setDialog(null); void client.invalidateQueries({ queryKey: libraryQueryKey }); }} /> : null}
  </div>;
}
function LibraryCover({ item, uploads }: { item: LibraryItem; uploads?: Upload[] }) { const { t } = useTranslation(); const artwork = item.source === "UPLOAD" ? uploads?.find(upload => upload.id === item.uploadId)?.coverUrl : item.artworkUrl; return artwork ? <img src={artwork} alt="" className="bag-cover" /> : <span className="bag-cover bag-cover-empty" aria-label={t("library.cover")}><svg aria-hidden="true" viewBox="0 0 32 32" width="32" height="32"><circle cx="16" cy="16" r="14" fill="none" stroke="currentColor" /><circle cx="16" cy="16" r="5" fill="currentColor" /></svg></span>; }
function OrganizeDialog(props: { item: LibraryItem; folderId: string | null; onClose: () => void }) {
  const { t } = useTranslation();
  return <Modal phoneSheet title={t("library.organize")} onClose={props.onClose}><FolderOrganizationForm {...props} /></Modal>;
}
function FolderOrganizationForm({ item, folderId, onClose }: { item: LibraryItem; folderId: string | null; onClose: () => void }) {
  const { t } = useTranslation(); const query = useLibrary(); const mutations = useLibraryMutations(); const [ids, setIds] = useState(item.folderIds); const [creatingFolder, setCreatingFolder] = useState(false);
  return <div className="flex flex-col gap-4"><FolderPickerTree folders={query.data?.folders ?? []} selectedIds={ids} onChange={setIds} onCreatingChange={setCreatingFolder} disabled={mutations.setFolders.isPending} initialParentId={folderId} onCreateFolder={body => mutations.createFolder.mutateAsync(body)} /><button type="button" className={buttonClass("primary")} disabled={mutations.setFolders.isPending || creatingFolder} onClick={() => { if (creatingFolder || mutations.setFolders.isPending) return; mutations.setFolders.mutate({ id: item.id, folderIds: ids }, { onSuccess: onClose }); }}>{t("library.apply")}</button>{mutations.setFolders.isError ? <p role="alert">{t(libraryErrorKey(mutations.setFolders.error))}</p> : null}</div>;
}
function FolderDialog({ kind, folder, onClose }: { kind: "create" | "rename" | "move" | "deleteFolder"; folder: LibraryFolder | null; onClose: () => void }) {
  const { t } = useTranslation(); const query = useLibrary(); const mutations = useLibraryMutations(); const [name, setName] = useState(kind === "rename" ? folder?.name ?? "" : ""); const [parentId, setParentId] = useState<string | null>(kind === "create" ? folder?.id ?? null : null); const [error, setError] = useState<unknown>(null), [pending, setPending] = useState(false);
  const folders = query.data?.folders ?? []; const targets = folder ? moveTargets(folders, folder.id, query.data?.limits.maxDepth) : folders;
  return <Modal phoneSheet title={t(`library.${kind === "create" ? "newFolder" : kind}`)} onClose={onClose}><form className="flex flex-col gap-4" onSubmit={async e => { e.preventDefault(); setPending(true); setError(null); try { if (kind === "create") await mutations.createFolder.mutateAsync({ name, parentId }); else if (folder) { if (kind === "rename") await mutations.renameFolder.mutateAsync({ id: folder.id, name }); if (kind === "move") await mutations.moveFolder.mutateAsync({ id: folder.id, parentId }); if (kind === "deleteFolder") await mutations.deleteFolder.mutateAsync(folder.id); } onClose(); } catch (error) { setError(error); } finally { setPending(false); } }}>
    {kind === "create" || kind === "rename" ? <label className="flex flex-col gap-2">{t("library.folderName")}<input className="min-h-12 w-full border border-border bg-bg p-3" value={name} onChange={e => setName(e.target.value)} /></label> : null}
    {kind === "move" ? <label className="flex flex-col gap-2">{t("library.parent")}<select className="min-h-12 w-full border border-border bg-bg p-3" value={parentId ?? ""} onChange={e => setParentId(e.target.value || null)}><option value="">{t("library.top")}</option>{targets.map(f => <option key={f.id} value={f.id}>{folderPath(folders, f.id).map(f => f.name).join(" / ")}</option>)}</select></label> : null}
    {kind === "deleteFolder" ? <p>{t("library.folderDeleteConfirm")}</p> : null}
    {error ? <p role="alert" className="text-danger">{t(libraryErrorKey(error), { defaultValue: t("library.error.generic") })}</p> : null}
    <button className={buttonClass(kind === "deleteFolder" ? "danger" : "primary")} disabled={pending || ((kind === "create" || kind === "rename") && !name.trim())}>{t(kind === "deleteFolder" ? "library.deleteFolder" : "library.apply")}</button>
  </form></Modal>;
}
