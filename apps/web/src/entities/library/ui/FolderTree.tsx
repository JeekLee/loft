import { useLayoutEffect, useRef, useState, type KeyboardEvent, type ReactNode } from "react";
import type { LibraryFolder, LibraryItem } from "@/shared/api/library";
import { useTranslation } from "@/shared/lib/i18n";
import { buildFolderTree, folderCount, folderPath, type FolderNode } from "../model/selectors";
import "./library.css";
export type FolderTreeProps = {
  folders: readonly LibraryFolder[]; items?: readonly LibraryItem[]; selectedId: string | null;
  onSelect: (id: string | null) => void; breadcrumbAction?: ReactNode; renderActions?: (folder: LibraryFolder) => ReactNode;
};
const keyboard = (event: KeyboardEvent<HTMLElement>) => {
  const nodes = Array.from(event.currentTarget.querySelectorAll<HTMLElement>('[role="treeitem"]'));
  const index = nodes.indexOf(document.activeElement as HTMLElement);
  const destination = event.key === "Home" ? 0 : event.key === "End" ? nodes.length - 1 : event.key === "ArrowDown" ? Math.min(nodes.length - 1, index + 1) : event.key === "ArrowUp" ? Math.max(0, index - 1) : -1;
  if (destination >= 0) { event.preventDefault(); nodes[destination]?.focus(); }
};
export function FolderTree({ folders, items = [], selectedId, onSelect, renderActions }: FolderTreeProps) {
  const { t } = useTranslation();
  const [focusId, setFocusId] = useState<string | null>(selectedId);
  const [collapsed, setCollapsed] = useState<Set<string>>(new Set());
  const tree = buildFolderTree(folders);
  const visibleIds = new Set<string>();
  const collectVisible = (nodes: FolderNode[]) => {
    for (const node of nodes) {
      visibleIds.add(node.id);
      if (!collapsed.has(node.id)) collectVisible(node.children);
    }
  };
  collectVisible(tree);
  const previousTrail = useRef<string[]>([]);
  const ownsFocus = useRef(false);
  const buttons = useRef(new Map<string | null, HTMLButtonElement>());
  const candidates = [...folderPath(folders, focusId).map(f => f.id).reverse(), ...previousTrail.current];
  const visibleFocusId = focusId === null ? null : visibleIds.has(focusId) ? focusId : candidates.find(id => visibleIds.has(id)) ?? null;
  useLayoutEffect(() => {
    previousTrail.current = folderPath(folders, visibleFocusId).map(f => f.id).reverse();
    if (focusId === visibleFocusId) return;
    setFocusId(visibleFocusId);
    // Only restore DOM focus when it belonged to this tree, never steal it from a dialog.
    if (ownsFocus.current) buttons.current.get(visibleFocusId)?.focus();
  }, [folders, focusId, visibleFocusId]);
  const bindButton = (id: string | null, node: HTMLButtonElement | null) => {
    if (node) buttons.current.set(id, node); else buttons.current.delete(id);
  };
  const toggle = (id: string, close: boolean) => setCollapsed(old => { const next = new Set(old); if (close) next.add(id); else next.delete(id); return next; });
  const branch = (nodes: FolderNode[], level: number): ReactNode => nodes.map(f => <li key={f.id}>
    <div className="library-tree-row">
      <button type="button" role="treeitem" aria-level={level} aria-selected={selectedId === f.id}
        aria-expanded={f.children.length ? !collapsed.has(f.id) : undefined}
        className="library-tree-label" ref={node => bindButton(f.id, node)} tabIndex={visibleFocusId === f.id ? 0 : -1} onFocus={() => setFocusId(f.id)} onClick={() => onSelect(f.id)}
        onKeyDown={e => { if (e.key === "ArrowRight" || e.key === "ArrowLeft") { e.preventDefault(); toggle(f.id, e.key === "ArrowLeft"); } }}>
        <span aria-hidden="true" onClick={e => { e.stopPropagation(); toggle(f.id, !collapsed.has(f.id)); }}>{f.children.length ? <svg viewBox="0 0 16 16" width="12" height="12"><path d={collapsed.has(f.id) ? "M5 2l6 6-6 6" : "M2 5l6 6 6-6"} fill="none" stroke="currentColor" /></svg> : null}</span>
        <span className="library-folder-name" title={f.name}>{f.name}</span><span className="text-xs text-text-muted">{folderCount(items, f.id)}</span>
      </button>

      {renderActions?.(f)}
    </div>
    {!collapsed.has(f.id) && f.children.length ? <ul role="group">{branch(f.children, level + 1)}</ul> : null}
  </li>);
  return <ul role="tree" aria-label={t("library.folders")} className="library-tree" onKeyDown={keyboard}
    onFocusCapture={() => { ownsFocus.current = true; }}
    onBlurCapture={event => { if (!event.currentTarget.contains(event.relatedTarget as Node | null)) ownsFocus.current = false; }}>
    <li><button type="button" role="treeitem" aria-level={1} aria-selected={selectedId === null} className="library-tree-label" ref={node => bindButton(null, node)} tabIndex={visibleFocusId === null ? 0 : -1} onFocus={() => setFocusId(null)} onClick={() => onSelect(null)}>{t("library.all")} <span>{items.length}</span></button></li>
    {branch(tree, 1)}
  </ul>;
}
export function FolderDrillDown({ folders, items = [], selectedId, onSelect, renderActions, breadcrumbAction }: FolderTreeProps) {
  const { t } = useTranslation();
  const path = folderPath(folders, selectedId);
  return <div className="library-drill">
    <nav aria-label={t("library.path")} className="library-tree-row">
      <button type="button" aria-label={t("library.up")} disabled={!selectedId} onClick={() => onSelect(path.at(-1)?.parentId ?? null)}>‹</button>
      <span className="library-breadcrumb">{[t("library.all"), ...path.map(f => f.name)].join(" / ")}</span>{breadcrumbAction}
    </nav>
    {buildFolderTree(folders, selectedId).map(f => <div key={f.id} className="library-tree-row">
      <button className="library-tree-label" type="button" onClick={() => onSelect(f.id)}>{f.name}<span>{t("library.count", { count: folderCount(items, f.id) })} ›</span></button>{renderActions?.(f)}
    </div>)}
  </div>;
}
