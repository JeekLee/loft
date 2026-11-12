// @vitest-environment jsdom
import { act, cleanup, fireEvent, render, screen, waitFor, within } from "@testing-library/react";
import { QueryClient, QueryClientProvider } from "@tanstack/react-query";
import { StrictMode } from "react";
import { StudioNoticeCards } from "@/widgets/studio-notice";
import { setupServer } from "msw/node";
import { afterAll, afterEach, beforeAll, expect, it, vi } from "vitest";
import { boardUnreadStore, setBoardUnread } from "@/entities/bulletin";
import { createWorld, WorldProvider } from "@/entities/world";
import { closeBoard, openBoard } from "@/features/game-shell";
import { createBulletinMock, createStudioMock, worldMessages as m } from "@/shared/api/mocks";
import { t } from "@/shared/lib/i18n";
import { BoardWindow } from "@/widgets/board-window";
const flags = vi.hoisted(() => ({ studioManagement: true, notifications: false }));
vi.mock("@/shared/config/features", async importOriginal => {
  const actual = await importOriginal<typeof import("@/shared/config/features")>();
  return { features: { ...actual.features, notifications: false, get studioManagement() { return flags.studioManagement; } } };
});
const server = setupServer();
beforeAll(() => server.listen({ onUnhandledRequest: "error" }));
afterAll(() => server.close());
afterEach(() => { flags.studioManagement = true; cleanup(); closeBoard(); server.resetHandlers(); });
function setup(studio = createStudioMock(), homeNotices = false) {
  const bulletin = createBulletinMock({ notices: [
    { id: "new", title: "Newest", body: "new body", pinned: false, createdAt: "2026-11-06T10:00:00Z", updatedAt: "2026-11-06T10:00:00Z" },
    { id: "pin", title: "Pinned", body: "<img src=x onerror=alert(1)>\nhttps://example.com", pinned: true, createdAt: "2026-11-01T10:00:00Z", updatedAt: "2026-11-01T10:00:00Z" },
    { id: "old", title: "Older", body: "old body", pinned: false, createdAt: "2026-11-02T10:00:00Z", updatedAt: "2026-11-02T10:00:00Z" },
  ] });
  server.use(...bulletin.handlers, ...studio.handlers);
  const client = new QueryClient({ defaultOptions: { queries: { retry: false }, mutations: { retry: false } } });
  const world = createWorld({ now: () => 0 });
  const sent: string[] = [];
  world.connected(msg => sent.push(msg.body.case!));
  world.receive(m.snapshot({ seq: 1, selfUserId: "u1", presences: [{ userId: "u1" }] }));
  render(<StrictMode><QueryClientProvider client={client}><WorldProvider world={world}>{homeNotices ? <StudioNoticeCards /> : null}<BoardWindow /></WorldProvider></QueryClientProvider></StrictMode>);
  return { world, sent, bulletin, studio };
}
it("orders pinned then newest, renders HTML-looking bodies as plain text and marks seen once each tab opening", async () => {
  const { bulletin } = setup();
  setBoardUnread(true);
  act(() => openBoard());
  await screen.findByRole("button", { name: /Pinned/ });
  const list = screen.getByRole("list", { name: t("board.notices") });
  expect(within(list).getAllByRole("button").map(b => b.textContent)).toEqual([expect.stringContaining("Pinned"), expect.stringContaining("Newest"), expect.stringContaining("Older")]);
  expect(screen.getByText(/<img src=x/).tagName).toBe("P");
  expect(screen.queryByRole("img")).toBeNull();
  expect(screen.queryByRole("link")).toBeNull();
  await waitFor(() => expect(bulletin.calls.filter(c => c === "seen")).toHaveLength(1));
  expect(boardUnreadStore.getState().boardUnread).toBe(false);
  fireEvent.click(within(list).getByRole("button", { name: /Newest/ }));
  expect(bulletin.calls.filter(c => c === "seen")).toHaveLength(1);
  act(() => openBoard("apply"));
  act(() => openBoard("notices"));
  await waitFor(() => expect(bulletin.calls.filter(c => c === "seen")).toHaveLength(2));
  act(() => closeBoard()); act(() => openBoard());
  await waitFor(() => expect(bulletin.calls.filter(c => c === "seen")).toHaveLength(3));
});
it("shows the empty notice state", async () => {
  setup(); server.use(...createBulletinMock({ notices: [] }).handlers);
  act(() => openBoard());
  expect(await screen.findByText(t("board.emptyTitle"))).toBeTruthy();
});
it("requests FloorList without opening elevator and shows public counts, locked and empty read-only rows", async () => {
  const { world, sent } = setup();
  act(() => openBoard("studios"));
  expect(sent.at(-1)).toBe("listFloors");
  expect(world.store.getState().elevator.open).toBe(false);
  act(() => world.receive(m.floorList([
    { floorId: "1", number: 1, online: 2 },
    { floorId: "2", number: 2, online: 1, slots: [{ slot: 1, name: "Locked room", state: 3, online: 2 }, { slot: 2, state: 1, name: "" }] },
  ], [{ slot: 1, name: "Public one", state: 2, online: 3, studioId: "public-1" }, { slot: 2, name: "Public two", state: 2, online: 4, studioId: "public-2" }])));
  expect(screen.getByText(/Public one/)).toBeTruthy(); expect(screen.getByText(/Public two/)).toBeTruthy();
  expect(screen.getAllByText(/비어있음/).length).toBeGreaterThan(0);
  expect(screen.getByText(t("board.locked"))).toBeTruthy();
  expect(screen.getByText(t("world.elevator.slotOnline", { count: 3 }))).toBeTruthy();
  const count = sent.length;
  act(() => world.receive(m.floorsChanged()));
  expect(sent.length).toBe(count + 1);
  act(() => openBoard("apply"));
  act(() => world.receive(m.floorsChanged()));
  expect(sent.length).toBe(count + 1);
});
it("form submits to pending with submitted time", async () => {
  setup(); act(() => openBoard("apply"));
  fireEvent.change(await screen.findByLabelText(t("studio.apply.name")), { target: { value: "Test room" } });
  fireEvent.click(screen.getByRole("button", { name: t("studio.apply.submit") }));
  expect(await screen.findByText(t("board.pending"))).toBeTruthy();
  expect(screen.getByText(/결과가 나오면/)).toBeTruthy();
});
it("approved notice acknowledges to owned state", async () => {
  const studio = createStudioMock({ studio: { name: "My room", floor: 2, slot: 3 }, notices: [{ id: "a", kind: "APPROVED", studioName: "My room", floor: 2, slot: 3, reason: null, createdAt: "2026-11-06T00:00:00Z" }] });
  setup(studio); act(() => openBoard("apply"));
  expect(await screen.findByText("2층 3번 작업실이 배정됐어요")).toBeTruthy();
  fireEvent.click(screen.getByRole("button", { name: t("board.ack") }));
  expect(await screen.findByText(t("board.owned"))).toBeTruthy();
  expect(studio.calls).toContain("ack a");
});
it("owned studio takes precedence over an old rejection", async () => {
  setup(createStudioMock({ studio: { name: "My room", floor: 2, slot: 1 }, notices: [{ id: "old", kind: "REJECTED", studioName: "Old", floor: null, slot: null, reason: "Old reason", createdAt: "2026-11-01T00:00:00Z" }] })); act(() => openBoard("apply"));
  expect(await screen.findByText(t("board.owned"))).toBeTruthy();
});
it("rejection shows the reason and acks before returning to form", async () => {
  const studio = createStudioMock({ notices: [{ id: "r", kind: "REJECTED", studioName: "Test", floor: null, slot: null, reason: "More detail", createdAt: "2026-11-06T00:00:00Z" }] });
  setup(studio); act(() => openBoard("apply"));
  expect(await screen.findByText(/More detail/)).toBeTruthy();
  fireEvent.click(screen.getByRole("button", { name: t("board.reapply") }));
  expect(await screen.findByLabelText(t("studio.apply.name"))).toBeTruthy();
  expect(studio.calls).toContain("ack r");
});
it("refreshes directory on StudioUpdated while open, and ignores updates after closing", () => {
  const { world, sent } = setup();
  act(() => openBoard("studios"));
  const before = sent.length;
  // Room updates without a local matching room still invalidate the directory.
  act(() => world.receive(m.studioUpdated({ seq: 2, floorId: "1" }, { studioId: "other", name: "Changed" })));
  expect(sent.length).toBe(before + 1);
  act(() => closeBoard());
  act(() => world.receive(m.floorsChanged()));
  expect(sent.length).toBe(before + 1);
});
it("keeps pending ahead of an old rejection", async () => {
  setup(createStudioMock({ application: { name: "Again" }, notices: [{ id: "old", kind: "REJECTED", studioName: "Old", floor: null, slot: null, reason: "Old reason", createdAt: "2026-11-01T00:00:00Z" }] }));
  act(() => openBoard("apply"));
  expect(await screen.findByText(t("board.pending"))).toBeTruthy();
  expect(screen.queryByText(/Old reason/)).toBeNull();
});
for (const fromBoard of [true, false]) {
  it(`shares acknowledgement with the home cards (${fromBoard ? "board" : "home"} dismisses)`, async () => {
    setup(createStudioMock({ studio: { name: "My room", floor: 2, slot: 3 }, notices: [{ id: "a", kind: "APPROVED", studioName: "My room", floor: 2, slot: 3, reason: null, createdAt: "2026-11-06T00:00:00Z" }] }), true);
    act(() => openBoard("apply"));
    await screen.findByText("2층 3번 작업실이 배정됐어요");
    if (fromBoard) fireEvent.click(screen.getByRole("button", { name: t("board.ack") }));
    else {
      act(() => closeBoard());
      const cards = screen.getByRole("region", { name: t("studio.notice.region") });
      fireEvent.click(within(cards).getByRole("button", { name: t("studio.notice.ack") }));
      await waitFor(() => expect(screen.queryByRole("region", { name: t("studio.notice.region") })).toBeNull());
      act(() => openBoard("apply"));
    }
    await screen.findByText(t("board.owned"));
    expect(screen.queryByRole("region", { name: t("studio.notice.region") })).toBeNull();
  });
}

it("shows a customized plate chip and full intro below the allocated name only", () => {
  const { world } = setup();
  act(() => openBoard("studios"));
  act(() => world.receive(m.floorList([
    { floorId: "1", number: 1, online: 0 },
    { floorId: "2", number: 2, online: 0, slots: [{ slot: 1, studioId: "s", name: "Sky room", state: 2, plateColor: "SKY", intro: "Full studio introduction" }] },
  ], [{ slot: 1, name: "Public", state: 2, intro: "Private data", studioId: "public-1" }])));
  expect(screen.getByText("Full studio introduction").tagName).toBe("P");
  const row = screen.getByText(/Sky room/).closest("li")!;
  expect(row.querySelector("[data-plate-color=SKY]")).toBeTruthy();
  expect(screen.queryByText("Private data")).toBeNull();
  expect(within(row).queryByRole("button")).toBeNull();
});

it("flag off keeps board rows without customization", () => {
  flags.studioManagement = false;
  const { world } = setup();
  act(() => openBoard("studios"));
  act(() => world.receive(m.floorList([{ floorId: "2", number: 2, online: 0, slots: [{ slot: 1, studioId: "s", name: "Old row", state: 2, plateColor: "SKY", intro: "Hidden intro" }] }])));
  expect(screen.queryByText("Hidden intro")).toBeNull();
  expect(screen.getByText(/Old row/).closest("li")!.querySelector("[data-plate-color]")).toBeNull();
});
