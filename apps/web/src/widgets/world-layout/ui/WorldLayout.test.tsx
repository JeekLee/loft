// @vitest-environment jsdom
import { act, cleanup, fireEvent, render, screen } from "@testing-library/react";
import { afterEach, describe, expect, it, vi } from "vitest";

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

  it("switches layout when the viewport crosses the breakpoint", () => {
    const resize = stubViewport(false);
    renderLayout();
    expect(panel()).toBeNull();

    resize(true);
    expect(panel()).not.toBeNull();
    expect(toggle()).toBeNull();
  });
});
