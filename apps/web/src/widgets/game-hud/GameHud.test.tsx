// @vitest-environment jsdom
import { cleanup, render, screen } from "@testing-library/react";
import { MemoryRouter } from "react-router";
import { afterEach, expect, it, vi } from "vitest";
import { t } from "@/shared/lib/i18n";
import { GameHud } from "./index";
const studio = vi.hoisted(() => ({ value: null as null | { name: string; locked: boolean } }));
const display = "루나#1234";
vi.mock("@/entities/viewer", () => ({ useViewer: () => ({ data: { nickname: { display: "루나#1234" } } }), isOnboarded: () => true, DisplayName: () => <span>{display}</span> }));
vi.mock("@/entities/world", () => ({ useWorldState: (selector: (s: object) => unknown) => selector({ floor: { number: 2 }, studio: studio.value }) }));
afterEach(() => { cleanup(); studio.value = null; });
for (const state of (["open", "connecting", "closed"] as const)) it(`keeps the ${state} connection pill visible with identity and floor`, () => {
  render(<MemoryRouter><GameHud notification={<span />} connection={<span role="status">{t(`connection.status.${state}`)}</span>} /></MemoryRouter>);
  expect(screen.getByRole("status").textContent).toBe(t(`connection.status.${state}`));
  expect(screen.getByText("루나#1234")).toBeTruthy();
  expect(screen.getByText(t("shell.floorLocation", { floor: 2 }))).toBeTruthy();
  expect(screen.getByRole("link", { name: t("settingsWindow.title") }).getAttribute("href")).toBe("/settings");
});

it("keeps floor, Korean studio name and lock together", () => {
  studio.value = { name: "공개 작업실 1", locked: true };
  render(<MemoryRouter><GameHud notification={<span />} connection={null} /></MemoryRouter>);
  expect(screen.getByText(t("shell.floorLocation", { floor: 2 }))).toBeTruthy();
  expect(screen.getByText(studio.value.name)).toBeTruthy();
  expect(screen.getByRole("img", { name: t("world.studio.locked") })).toBeTruthy();
});

it("keeps identity then location in one angular HUD without the in-world wordmark", () => {
  const { container } = render(<MemoryRouter><GameHud notification={<span />} connection={<span role="status">{t("connection.status.open")}</span>} /></MemoryRouter>);
  const hud = container.querySelector("[data-shell-hud]")!;
  const location = screen.getByRole("group", { name: t("shell.floorLocation", { floor: 2 }) });
  expect(hud.contains(location)).toBe(true);
  expect(hud.children[0]?.contains(screen.getByText(display))).toBe(true);
  expect(hud.children[1]).toBe(location);
  expect(location.className).toContain("border-l");
  expect(location.className).not.toContain("absolute");
  expect(hud.className).not.toContain("rounded");
  expect(screen.queryByRole("heading")).toBeNull();
  expect(screen.queryByText("Loft")).toBeNull();
});

it("truncates long studio names while exposing the full location and lock state", () => {
  const name = "아주 긴 이름을 가진 한밤의 음악 연습과 공연을 위한 공개 작업실";
  studio.value = { name, locked: true };
  render(<MemoryRouter><GameHud notification={<span />} connection={null} /></MemoryRouter>);
  const location = `${t("shell.floorLocation", { floor: 2 })} / ${name}`;
  const group = screen.getByRole("group", { name: `${location} (${t("world.studio.locked")})` });
  expect(group.title).toBe(location);
  expect(group.className).toContain("max-w-xs");
  expect(group.className).toContain("min-w-0");
  expect(group.className).toContain("pointer-events-auto");
  const label = screen.getByText(name);
  expect(label.className).toContain("truncate");
  expect(label.title).toBe(name);
  expect(group.contains(screen.getByRole("img", { name: t("world.studio.locked") }))).toBe(true);
});
