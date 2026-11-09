// @vitest-environment jsdom
import { afterEach, expect, it, vi } from "vitest";
import { afterPhoneSheetClose } from "./after-close";
afterEach(() => window.history.replaceState(null, ""));
it("runs only after the sheet history entry has been removed", () => {
  window.history.replaceState({ loftOverlay: "sheet" }, "");
  const close = vi.fn(), run = vi.fn();
  afterPhoneSheetClose(close, run);
  expect(close).toHaveBeenCalledOnce(); expect(run).not.toHaveBeenCalled();
  window.dispatchEvent(new PopStateEvent("popstate"));
  expect(run).toHaveBeenCalledOnce();
  window.dispatchEvent(new PopStateEvent("popstate")); expect(run).toHaveBeenCalledOnce();
});
it("runs immediately when no sheet owns history", () => {
  const calls: string[] = [];
  afterPhoneSheetClose(() => calls.push("close"), () => calls.push("visit"));
  expect(calls).toEqual(["close", "visit"]);
});
