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
  render(<MemoryRouter><GameHud connection={<span role="status">{t(`connection.status.${state}`)}</span>} /></MemoryRouter>);
  expect(screen.getByRole("status").textContent).toBe(t(`connection.status.${state}`));
  expect(screen.getByText("루나#1234")).toBeTruthy();
  expect(screen.getByText(t("shell.floorLocation", { floor: 2 }))).toBeTruthy();
  expect(screen.getByRole("link", { name: t("settingsWindow.title") }).getAttribute("href")).toBe("/settings");
});

it("keeps floor, Korean studio name and lock together", () => {
  studio.value = { name: "공개 작업실 1", locked: true };
  render(<MemoryRouter><GameHud connection={null} /></MemoryRouter>);
  expect(screen.getByText(t("shell.floorLocation", { floor: 2 }))).toBeTruthy();
  expect(screen.getByText(studio.value.name)).toBeTruthy();
  expect(screen.getByRole("img", { name: t("world.studio.locked") })).toBeTruthy();
});
