// @vitest-environment jsdom
import { cleanup, fireEvent, render, screen } from "@testing-library/react";
import { useEffect } from "react";
import { afterEach, expect, it, vi } from "vitest";
import { t } from "@/shared/lib/i18n";
import { WorldLayout } from "./WorldLayout";
const text = { player: "player", map: "map", hud: "hud", quick: "quick", summary: "summary", last: "last" };
afterEach(() => { cleanup(); vi.unstubAllGlobals(); });
function setup(landscape = false) {
  vi.stubGlobal("matchMedia", (q: string) => ({ matches: q.includes("max-width") || (landscape && q.includes("orientation")), addEventListener: vi.fn(), removeEventListener: vi.fn() }));
  const mounts = vi.fn();
  function Player() { useEffect(() => { mounts(); }, []); return <iframe title={text.player} />; }
  const view = render(<WorldLayout map={<button>{text.map}</button>} hud={<button>{text.hud}</button>} controls={<button>{text.quick}</button>} summary={text.summary} panel={<><Player /><button>{text.last}</button></>} />);
  return { ...view, mounts };
}
it("starts at peek; half stays nonmodal; full isolates and traps; Escape returns to half without remount", () => {
  setup();
  const player = screen.getByTitle("player");
  expect(document.querySelector("[data-sheet-state]")?.getAttribute("data-sheet-state")).toBe("peek");
  fireEvent.click(screen.getByRole("button", { name: t("shell.panelOpen") }));
  expect(screen.queryByRole("dialog")).toBeNull();
  expect(screen.getByText("map").closest("[inert]")).toBeNull();
  fireEvent.click(screen.getByRole("button", { name: t("shell.panelExpand") }));
  const dialog = screen.getByRole("dialog");
  expect(screen.getByText("map").closest("[inert]")).not.toBeNull();
  expect(screen.getByText("quick").closest("[inert]")).not.toBeNull();
  const first = dialog.querySelector("button")!;
  screen.getByText("last").focus();
  fireEvent.keyDown(screen.getByText("last"), { key: "Tab" });
  expect(document.activeElement).toBe(first);
  fireEvent.keyDown(first, { key: "Escape" });
  expect(screen.queryByRole("dialog")).toBeNull();
  expect(screen.getByText("map").closest("[inert]")).toBeNull();
  expect(screen.getByTitle("player")).toBe(player);
});
it("keeps the landscape drawer player mounted across disclosure", () => {
  const { mounts } = setup(true);
  const player = screen.getByTitle("player");
  fireEvent.click(screen.getByRole("button", { name: t("shell.panelOpen") }));
  fireEvent.click(screen.getByRole("button", { name: t("shell.panelClose") }));
  expect(screen.getByTitle("player")).toBe(player);
  expect(mounts).toHaveBeenCalledTimes(1);
});
