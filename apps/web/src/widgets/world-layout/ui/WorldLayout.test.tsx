// @vitest-environment jsdom
import { act, cleanup, fireEvent, render, screen } from "@testing-library/react";
import { useEffect, useState } from "react";
import { afterEach, describe, expect, it, vi } from "vitest";

import { t } from "@/shared/lib/i18n";
import { Modal } from "@/shared/ui/modal";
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
    expect(query).toBe(wideLayoutQuery);
    return mql;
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
const dialogNames = { open: "open dialog", title: "dialog", input: "inside" };
const renderLayout = () =>
  render(
    <WorldLayout
      header={slot(names.header)}
      map={slot(names.map)}
      controls={slot(names.controls)}
      panel={slot(names.people)}
    />,
  );

const panel = () => screen.queryByRole("complementary", { name: t("world.panel.label") });
const toggle = () => screen.queryByRole("button", { name: t("world.panel.open") });

describe("WorldLayout", () => {
  it("is 900px or wider: map and a fixed side panel, no toggle", () => {
    stubViewport(true);
    renderLayout();
    expect(wideLayoutQuery).toBe("(min-width: 900px)");
    expect(panel()?.textContent).toContain("people");
    expect(toggle()).toBeNull();
    expect(screen.getByText("map")).toBeTruthy();
    expect(screen.getByText("controls")).toBeTruthy();
  });

  it("below 900px: the map keeps the width and the panel is a drawer behind a toggle", () => {
    stubViewport(false);
    renderLayout();

    expect(panel()).toBeNull();
    const button = toggle()!;
    expect(button.getAttribute("aria-expanded")).toBe("false");

    fireEvent.click(button);
    expect(button.getAttribute("aria-expanded")).toBe("true");
    expect(panel()?.textContent).toContain("people");
    expect(button.getAttribute("aria-controls")).toBe(panel()?.id);

    // Escape (or the close button) closes it and gives the focus back to the toggle.
    fireEvent.keyDown(panel()!, { key: "Escape" });
    expect(panel()).toBeNull();
    expect(document.activeElement).toBe(button);

    fireEvent.click(button);
    fireEvent.click(screen.getByRole("button", { name: t("world.panel.close") }));
    expect(panel()).toBeNull();
  });

  it("below 900px the closed drawer stays mounted off-canvas (M5 ruling R30: a studio's YouTube player keeps playing)", () => {
    stubViewport(false);
    const mounts = vi.fn();
    const unmounts = vi.fn();
    function Probe() {
      useEffect(() => {
        mounts();
        return unmounts;
      }, []);
      return <p>{names.people}</p>;
    }
    render(<WorldLayout header={slot(names.header)} map={slot(names.map)} controls={slot(names.controls)} panel={<Probe />} />);
    expect(mounts).toHaveBeenCalledTimes(1);
    // Closed: in the DOM, but hidden from assistive tech and unreachable by keyboard or pointer.
    const drawer = screen.getByText(names.people).closest("aside")!;
    expect(drawer.getAttribute("aria-hidden")).toBe("true");
    expect(drawer.hasAttribute("inert")).toBe(true);
    expect(drawer.className).toContain("translate-x-full");
    expect(drawer.className).not.toMatch(/\b(hidden|invisible)\b/u);

    fireEvent.click(toggle()!);
    expect(panel()).toBe(drawer);
    expect(drawer.hasAttribute("inert")).toBe(false);
    expect(drawer.className).not.toContain("translate-x-full");
    fireEvent.click(screen.getByRole("button", { name: t("world.panel.close") }));
    expect(panel()).toBeNull();
    expect(drawer.isConnected).toBe(true);
    expect(mounts).toHaveBeenCalledTimes(1);
    expect(unmounts).not.toHaveBeenCalled();
  });

  it("switches layout when the viewport crosses the breakpoint", () => {
    const resize = stubViewport(false);
    renderLayout();
    expect(panel()).toBeNull();

    resize(true);
    expect(panel()).not.toBeNull();
    expect(toggle()).toBeNull();
  });

  it("Escape inside a dialog portaled from the drawer closes the dialog only (review V7 I2)", () => {
    stubViewport(false);
    function PanelWithDialog() {
      const [open, setOpen] = useState(false);
      return (
        <>
          <button type="button" onClick={() => setOpen(true)}>
            {dialogNames.open}
          </button>
          {open ? (
            <Modal title={dialogNames.title} onClose={() => setOpen(false)}>
              <input aria-label={dialogNames.input} />
            </Modal>
          ) : null}
        </>
      );
    }
    render(
      <WorldLayout header={slot(names.header)} map={slot(names.map)} controls={slot(names.controls)} panel={<PanelWithDialog />} />,
    );
    fireEvent.click(toggle()!);
    fireEvent.click(screen.getByRole("button", { name: dialogNames.open }));
    fireEvent.keyDown(screen.getByRole("textbox", { name: dialogNames.input }), { key: "Escape" });
    expect(screen.queryByRole("dialog")).toBeNull();
    expect(panel()).toBeTruthy();
  });
});


describe("floating shell", () => {
  it("fills the map, removes the header and collapses without replacing the player", () => {
    const resize = stubViewport(true);
    const mounts = vi.fn();
    function Player() {
      useEffect(() => { mounts(); }, []);
      return <iframe title={names.people} />;
    }
    render(<WorldLayout floating header={slot(names.header)} map={slot(names.map)} controls={slot(names.controls)} panel={<Player />} summary={slot(names.people)} />);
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
  const { rerender } = render(<WorldLayout floating header={null} map={null} controls={null} panel={slot(names.people)} />);
  expect(screen.queryByRole("complementary", { name: t("shell.panelRegion") })).toBeNull();
  rerender(<WorldLayout floating panelRequired header={null} map={null} controls={null} panel={slot(names.people)} />);
  expect(screen.getByRole("complementary", { name: t("shell.panelRegion") })).toBeTruthy();
  fireEvent.click(screen.getByRole("button", { name: t("shell.panelClose") }));
  expect(screen.queryByRole("complementary", { name: t("shell.panelRegion") })).toBeNull();
});
