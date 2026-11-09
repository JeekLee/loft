import { flushSync } from "react-dom";

/** A phone sheet owns a history entry. Finish its Back before opening a successor dialog. */
export function afterPhoneSheetClose(close: () => void, run: () => void) {
  if (!window.history.state?.loftOverlay) { close(); run(); return; }
  window.addEventListener("popstate", run, { once: true });
  // Cleanup calls history.back(); registering first also handles a synchronous test history adapter.
  flushSync(close);
}
