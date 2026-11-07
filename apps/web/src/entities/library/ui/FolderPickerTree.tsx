import { useId, useState, type CSSProperties, type ReactNode } from "react";
import type { LibraryFolder } from "@/shared/api/library";
import { useTranslation } from "@/shared/lib/i18n";
import { tokens } from "@/shared/ui/tokens";
import { buttonClass } from "@/shared/ui/button";
import { libraryErrorKey } from "../model/errors";
import { buildFolderTree, type FolderNode } from "../model/selectors";
import "./library.css";
export type FolderPickerTreeProps = {
  folders: readonly LibraryFolder[]; selectedIds: readonly string[]; onChange: (ids: string[]) => void;
  onCreateFolder: (body: { name: string; parentId: string | null }) => Promise<LibraryFolder>;
  initialParentId?: string | null; disabled?: boolean;
  /** True until creation, awaited refresh, and selected-id delivery have finished. */
  onCreatingChange?: (creating: boolean) => void;
};
export function FolderPickerTree({ folders, selectedIds, onChange, onCreateFolder, initialParentId = null, disabled = false, onCreatingChange }: FolderPickerTreeProps) {
  const { t } = useTranslation(); const nameId = useId();
  const [parentId, setParentId] = useState<string | null>(initialParentId);
  const [creating, setCreating] = useState(false), [pending, setPending] = useState(false), [name, setName] = useState("");
  const [error, setError] = useState<unknown>(null);
  const branches = (nodes: FolderNode[]): ReactNode => nodes.map(f => <li key={f.id}>
    <label className="library-picker-row">
      <input type="checkbox" checked={selectedIds.includes(f.id)} disabled={disabled || pending} onFocus={() => setParentId(f.id)} onChange={e => { setParentId(f.id); onChange(e.target.checked ? [...selectedIds, f.id] : selectedIds.filter(id => id !== f.id)); }} />
      <span>{f.name}</span>
    </label>{f.children.length ? <ul>{branches(f.children)}</ul> : null}
  </li>);
  return <div className="library-picker" style={{ "--library-picker-height": tokens.layout.inventory.pickerHeight } as CSSProperties}>
    <p className="text-sm text-text-muted">{t("library.pickHint")}</p>
    <ul><li><label className="library-picker-row"><input type="checkbox" checked disabled onFocus={() => setParentId(null)} />{t("library.all")}</label></li>{branches(buildFolderTree(folders))}</ul>
    <button type="button" className={buttonClass("secondary")} disabled={disabled || pending} onClick={() => setCreating(true)}>{t("library.newFolder")}</button>
    {creating ? <div className="flex flex-col gap-2">
      <label className="flex flex-col gap-2" htmlFor={nameId}>{t("library.folderName")}<input className="min-h-12 w-full border border-border bg-bg p-3" id={nameId} value={name} onChange={e => setName(e.target.value)} /></label>
      <label className="flex flex-col gap-2">{t("library.parent")}<select className="min-h-12 w-full border border-border bg-bg p-3" value={parentId ?? ""} onChange={e => setParentId(e.target.value || null)}><option value="">{t("library.top")}</option>{folders.map(f => <option key={f.id} value={f.id}>{f.name}</option>)}</select></label>
      <button type="button" className={buttonClass("primary")} disabled={!name.trim() || pending} onClick={async () => { setPending(true); onCreatingChange?.(true); setError(null); try { const folder = await onCreateFolder({ name: name.trim(), parentId }); onChange([...selectedIds, folder.id]); setName(""); setCreating(false); } catch (error) { setError(error); } finally { setPending(false); onCreatingChange?.(false); } }}>{t("library.create")}</button>
      {error ? <p role="alert" className="text-danger">{t(libraryErrorKey(error))}</p> : null}
    </div> : null}
  </div>;
}
