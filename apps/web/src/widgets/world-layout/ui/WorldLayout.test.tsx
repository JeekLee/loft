// @vitest-environment jsdom
import { act, cleanup, fireEvent, render, screen } from "@testing-library/react";
import { useEffect, useState } from "react";
import { afterEach, describe, expect, it, vi } from "vitest";

import { Modal } from "@/shared/ui/modal";
import { t } from "@/shared/lib/i18n";
import { wideLayoutQuery } from "@/shared/ui/tokens";

import { WorldLayout } from "./WorldLayout";

afterEach(cleanup);

function stubViewport(wide: boolean) {
  const listeners = new Set<() => void>();
  const mql = {
    matches: wide,
    addEventListener: (_: string, l: () => void) => listeners.add(l),
    removeEventListener: (_: string, l: () => void) => listeners.delete(l),
  };
  const matchMedia = vi.fn((query: string) => {
    return query === wideLayoutQuery ? mql : { ...mql, matches: false };
  });
  vi.stubGlobal("matchMedia", matchMedia);
  return (next: boolean) =>
    act(() => {
      mql.matches = next;
      listeners.forEach((l) => l());
    });
}

const names = { header: "header", map: "map", controls: "controls", people: "people" };
const slot = (name: string) => <p>{name}</p>;
describe("floating shell", () => {
  it("fills the map, removes the header and collapses without replacing the player", () => {
    const resize = stubViewport(true);
    const mounts = vi.fn();
    function Player() {
      useEffect(() => { mounts(); }, []);
      return <iframe title={names.people} />;
    }
    render(<WorldLayout map={slot(names.map)} controls={slot(names.controls)} panel={<Player />} summary={slot(names.people)} />);
    expect(document.querySelector("header")).toBeNull();
    const player = screen.getByTitle(names.people);
    const disclosure = screen.getByRole("button", { name: t("shell.panelClose") });
    expect(disclosure.getAttribute("aria-expanded")).toBe("true");
    expect(disclosure.getAttribute("aria-controls")).toBe(player.closest("aside")?.id);
    fireEvent.click(screen.getByRole("button", { name: t("shell.panelClose") }));
    expect(screen.queryByRole("complementary", { name: t("shell.panelRegion") })).toBeNull();
    expect(player.closest("aside")?.hasAttribute("inert")).toBe(true);
    expect(screen.getByRole("button", { name: t("shell.panelOpen") }).getAttribute("aria-expanded")).toBe("false");
    fireEvent.click(screen.getByRole("button", { name: t("shell.panelOpen") }));
    expect(screen.getByTitle(names.people)).toBe(player);
    resize(false);
    expect(screen.getByTitle(names.people)).toBe(player);
    expect(mounts).toHaveBeenCalledTimes(1);
  });
});


it("reveals performer lyrics in the phone drawer without locking its disclosure", () => {
  stubViewport(false);
  const { rerender } = render(<WorldLayout map={null} controls={null} panel={slot(names.people)} />);
  expect(screen.queryByRole("complementary", { name: t("shell.panelRegion") })).toBeNull();
  rerender(<WorldLayout panelRequired map={null} controls={null} panel={slot(names.people)} />);
  expect(screen.getByRole("complementary", { name: t("shell.panelRegion") })).toBeTruthy();
  fireEvent.click(screen.getByRole("button", { name: t("shell.panelClose") }));
  expect(screen.queryByRole("complementary", { name: t("shell.panelRegion") })).toBeNull();
});

it("Escape in a panel dialog closes only that dialog", () => {
  stubViewport(false);
  const dialogNames = { open: "open dialog", title: "dialog", input: "inside" };
  function PanelWithDialog() {
    const [open, setOpen] = useState(false);
    return <>
      <button onClick={() => setOpen(true)}>{dialogNames.open}</button>
      {open ? <Modal title={dialogNames.title} onClose={() => setOpen(false)}><input aria-label={dialogNames.input} /></Modal> : null}
    </>;
  }
  render(<WorldLayout map={null} controls={null} panel={<PanelWithDialog />} />);
  fireEvent.click(screen.getByRole("button", { name: t("shell.panelOpen") }));
  fireEvent.click(screen.getByRole("button", { name: "open dialog" }));
  fireEvent.keyDown(screen.getByRole("textbox", { name: "inside" }), { key: "Escape" });
  expect(screen.queryByRole("dialog")).toBeNull();
  expect(screen.getByRole("complementary", { name: t("shell.panelRegion") })).toBeTruthy();
});

it("notice height never changes camera insets or collapses the drawer", () => {
  stubViewport(true);
  const callbacks: (() => void)[] = [];
  vi.stubGlobal("ResizeObserver", class {
    constructor(callback: () => void) { callbacks.push(callback); }
    observe() {} disconnect() {}
  });
  const rect = (x: number, y: number, width: number, height: number) => ({ x, y, width, height, top: y, left: x, right: x + width, bottom: y + height, toJSON() {} });
  let noticeHeight = 0;
  const spy = vi.spyOn(HTMLElement.prototype, "getBoundingClientRect").mockImplementation(function (this: HTMLElement) {
    if (this.classList.contains("game-shell")) return rect(0, 0, 1920, 1080);
    if (this.hasAttribute("data-shell-controls")) return rect(0, 1000, 500, 60);
    if (this.hasAttribute("data-shell-notices")) return rect(0, 100, 400, noticeHeight);
    return rect(0, 0, 0, 0);
  });
  let latest = {};
  const map = (insets: object) => { latest = insets; return null; };
  const props = { map, controls: null, panel: null };
  const { rerender } = render(<WorldLayout {...props} />);
  const before = { ...latest };
  noticeHeight = 900;
  rerender(<WorldLayout {...props} overlay={slot(names.header)} notices={slot(names.map)} />);
  act(() => callbacks.forEach(callback => callback()));
  expect(latest).toEqual(before);
  expect(screen.getByRole("button", { name: t("shell.panelClose") })).toBeTruthy();
  spy.mockRestore();
  vi.unstubAllGlobals();
});
