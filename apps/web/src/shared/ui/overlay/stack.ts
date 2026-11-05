import { layer } from "@/shared/ui/tokens";
import { getTabbables } from "./tabbable";

type Overlay = {
  container: HTMLElement;
  /** Inline sheets keep their media DOM mounted when modal ownership ends. */
  preserveContainer?: boolean;
  dismissOnBack?: boolean;
  panel: HTMLElement;
  baseLayer: number;
  onClose: () => void;
  initialFocus: () => HTMLElement | null;
  returnFocus: HTMLElement | null;
};
type Entry = Overlay & { returnOwner?: Entry };
const stack: Entry[] = [];
// The stack owns only the inert attributes it changes, across all open dialogs.
const originalInert = new Map<Element, boolean>();
const top = () => stack.at(-1);
let observer: MutationObserver | null = null;
function sync() {
  const active = top();
  for (const child of document.body.children) {
    if (!originalInert.has(child))
      originalInert.set(child, child.hasAttribute("inert"));
    child.toggleAttribute(
      "inert",
      active ? child !== active.container : originalInert.get(child),
    );
  }
  let previous: number = layer.map;
  for (const entry of stack) {
    const zIndex = Math.max(entry.baseLayer, previous + 1);
    entry.container.style.position = "relative";
    entry.container.style.zIndex = String(zIndex);
    previous = zIndex;
  }
  if (!active) originalInert.clear();
}
function onKeyDown(event: KeyboardEvent) {
  const active = top();
  if (!active || event.defaultPrevented) return;
  if (event.key === "Escape") {
    event.preventDefault();
    active.onClose();
    return;
  }
  if (event.key !== "Tab") return;
  const items = getTabbables(active.panel);
  const first = items[0];
  const last = items.at(-1);
  if (!first || !last) {
    event.preventDefault();
    active.panel.focus();
    return;
  }
  if (!items.includes(document.activeElement as HTMLElement)) {
    event.preventDefault();
    (event.shiftKey ? last : first).focus();
  } else if (event.shiftKey && document.activeElement === first) {
    event.preventDefault();
    last.focus();
  } else if (!event.shiftKey && document.activeElement === last) {
    event.preventDefault();
    first.focus();
  }
}

/** Register after the portal is attached. Only the last registered overlay owns input. */
export function pushOverlay(overlay: Overlay): () => void {
  // Record ownership while the opener is still connected; React removes portal children before effect cleanup.
  const entry: Entry = {
    ...overlay,
    returnOwner: stack.findLast(
      (owner) =>
        overlay.returnFocus !== null &&
        owner.panel.contains(overlay.returnFocus),
    ),
  };
  if (!stack.length) {
    document.addEventListener("keydown", onKeyDown);
    observer = new MutationObserver(sync);
    observer.observe(document.body, { childList: true });
  }
  let disposed = false;
  let ownsHistory = false;
  const historyKey = crypto.randomUUID();
  const onBack = () => {
    if (!ownsHistory || top() !== entry || window.history.state?.loftOverlay === historyKey) return;
    ownsHistory = false;
    entry.onClose();
  };
  if (overlay.dismissOnBack) {
    // StrictMode replays setup/cleanup; only the surviving registration gets an entry.
    queueMicrotask(() => {
      if (disposed) return;
      window.history.pushState({ ...window.history.state, loftOverlay: historyKey }, "");
      ownsHistory = true;
      window.addEventListener("popstate", onBack);
    });
  }
  stack.push(entry);
  sync();
  const initial = entry.initialFocus();
  if (initial && !initial.matches(":disabled") && !initial.closest("[hidden],[inert]")) initial.focus();
  else entry.panel.focus();
  return () => {
    disposed = true;
    window.removeEventListener("popstate", onBack);
    if (ownsHistory && window.history.state?.loftOverlay === historyKey) window.history.back();
    const index = stack.indexOf(entry);
    if (index < 0) return;
    const wasTop = top() === entry;
    // If a parent disappears before its child, bypass the disconnected child opener.
    for (const child of stack.slice(index + 1)) {
      if (child.returnOwner === entry) {
        child.returnFocus = entry.returnFocus;
        child.returnOwner = entry.returnOwner;
      }
    }
    stack.splice(index, 1);
    entry.container.toggleAttribute(
      "inert",
      originalInert.get(entry.container) ?? false,
    );
    originalInert.delete(entry.container);
    if (!entry.preserveContainer) entry.container.remove();
    sync();
    if (!stack.length) {
      document.removeEventListener("keydown", onKeyDown);
      observer?.disconnect();
      observer = null;
    }
    if (
      wasTop &&
      entry.returnFocus?.isConnected &&
      !entry.returnFocus.closest("[inert]")
    )
      entry.returnFocus.focus();
  };
}
