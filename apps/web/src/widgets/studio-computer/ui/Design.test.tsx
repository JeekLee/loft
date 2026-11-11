// @vitest-environment jsdom
import { QueryClient, QueryClientProvider } from "@tanstack/react-query";
import { act, cleanup, fireEvent, render, screen, waitFor, within } from "@testing-library/react";
import { StudioKind } from "@loft/protocol";
import { http, HttpResponse } from "msw";
import { setupServer } from "msw/node";
import { afterAll, afterEach, beforeAll, expect, it, vi } from "vitest";
import { createWorld, WorldProvider } from "@/entities/world";
import { activeWindowStore, openComputer } from "@/features/game-shell";
import { StudioComputer } from "@/widgets/studio-computer";
import { createStudioMock, createStudioAnnouncementMock, createPlaybackMock, worldMessages as m } from "@/shared/api/mocks";
import { createPerform, PerformProvider } from "@/entities/perform";
import { create, PerformStateSchema } from "@loft/protocol";
import { t } from "@/shared/lib/i18n";
import palette from "../../../../public/assets/art/palette.json";
vi.mock("@/shared/config/features", () => ({
  features: { studios: true, studioManagement: true, playback: true, studioDesigns: true, studioPlaylist: true, studioNotices: true },
}));
const server = setupServer();
beforeAll(() => server.listen({ onUnhandledRequest: "error" }));
afterEach(() => {
  cleanup();
  server.resetHandlers();
  activeWindowStore.setState({ active: null });
});
afterAll(() => server.close());
function setup({ regulars = 0, guests = true, owner = true } = {}) {
  const mock = createStudioMock({
    self: { userId: "self", name: "루나", tag: "1234" },
    studio: { name: "달빛", floor: 2, slot: 1 },
    members: [{ userId: "guest", name: "솔", tag: "1111" }],
    regulars: Array.from({ length: regulars }, (_, n) => ({
      userId: `regular-${n}`,
      name: `단골${n}`,
      tag: "2222",
      addedAt: "2026-11-06T00:00:00Z",
    })),
  });
  server.use(
    ...mock.handlers,
    ...createStudioAnnouncementMock().handlers,
    http.get("*/api/studios/studio-1/playlist", () => HttpResponse.json({ studioId: "studio-1", items: [], max: 50, nowPlayingItemId: null })),
    ...createPlaybackMock({ isOwner: () => true }).handlers,
    http.get("*/assets/art/palette.json", () => HttpResponse.json(palette)),
  );
  const send = vi.fn();
  const world = createWorld({ now: () => 0 });
  world.connected(send);
  world.receive(
    m.snapshot({
      selfUserId: "self",
      presences: [
        { userId: "self" },
        ...(guests ? [{ userId: "guest", displayName: "솔", tag: "1111" }] : []),
      ],
      studio: {
        studioId: "studio-1",
        name: "달빛",
        ownerUserId: owner ? "self" : "other",
        kind: StudioKind.ALLOCATED,
        floorId: "2",
        slot: 1,
      },
    }),
  );
  const client = new QueryClient({
    defaultOptions: { queries: { retry: false }, mutations: { retry: false } },
  });
  const perform = createPerform();
  perform.setScope("studio-1");
  openComputer();
  render(
    <QueryClientProvider client={client}>
      <WorldProvider world={world}>
        <PerformProvider perform={perform}><StudioComputer /></PerformProvider>
      </WorldProvider>
    </QueryClientProvider>,
  );
  return { world, send, mock, client, perform };
}
async function tab(name: string) {
  fireEvent.click(screen.getByRole("tab", { name }));
}
it("renders design within the studio category with five cards and the current marker", async () => {
  setup();
  expect(screen.getAllByRole("tab").map(tab => tab.textContent)).toEqual(["기본 관리", "디자인", "문 꾸미기", "기본 재생목록", "큐 권한", "단골", "내보내기", "공지"]);
  await tab("디자인");
  expect(await screen.findByRole("button", { name: /기본.*지금 디자인/u })).toHaveProperty("disabled", true);
  expect(screen.getByRole("button", { name: /리스닝 룸/u })).toBeTruthy();
});

it("does not show the tab to a guest", () => {
  setup({ owner: false });
  expect(screen.queryByRole("tab", { name: "디자인" })).toBeNull();
});
it("confirms only with others, updates occupancy live and mentions an active perform", async () => {
  const { world, perform } = setup();
  act(() => {
    perform.receive(create(PerformStateSchema, { studioId: "studio-1", itemId: "song", version: 1n, performerUserId: "guest" }));
    perform.setPlaying("song");
  });
  await tab("디자인");
  fireEvent.click(await screen.findByRole("button", { name: /리스닝 룸/u }));
  expect(screen.getByRole("dialog", { name: "리스닝 룸으로 바꿀까요?" }).textContent).toContain("안에 있는 2명은");
  expect(screen.getByText("공연 중인 사람은 새 무대로 옮겨져요.")).toBeTruthy();
  act(() => world.store.setState({ people: { self: world.store.getState().people.self! } }));
  expect(screen.getByRole("dialog", { name: "리스닝 룸으로 바꿀까요?" }).textContent).toContain("안에 있는 1명은");
  fireEvent.click(screen.getByRole("button", { name: "취소" }));
  expect(screen.queryByRole("dialog", { name: "리스닝 룸으로 바꿀까요?" })).toBeNull();
});
it.each([true, false])("applies with guests=%s, marks own redesign before PUT and refreshes current", async (guests) => {
  const { world, client } = setup({ guests });
  const own = vi.spyOn(world, "expectOwnRedesign");
  let current = "default";
  server.use(http.get("*/api/me/studio", () => HttpResponse.json({ studio: { id: "studio-1", design: current }, notices: [], application: null })), http.put("*/api/me/studio/design", async ({ request }) => {
    expect(own).toHaveBeenCalledWith("studio-1");
    current = (await request.json() as { design: string }).design;
    return HttpResponse.json({ design: current });
  }));
  await client.invalidateQueries({ queryKey: ["studio", "me"] });
  await tab("디자인");
  fireEvent.click(await screen.findByRole("button", { name: /리스닝 룸/u }));
  if (guests) {
    expect(current).toBe("default");
    fireEvent.click(within(screen.getByRole("dialog", { name: "리스닝 룸으로 바꿀까요?" })).getByRole("button", { name: "바꾸기" }));
  } else expect(screen.queryByRole("dialog", { name: "리스닝 룸으로 바꿀까요?" })).toBeNull();
  await waitFor(() => expect(screen.getByRole("button", { name: /리스닝 룸/u })).toHaveProperty("disabled", true));
  expect(current).toBe("listening");
  expect(screen.queryByRole("dialog", { name: "리스닝 룸으로 바꿀까요?" })).toBeNull();
});
it.each([["STU-031", 429, "잠시 후에 다시 바꿀 수 있어요"], ["COM-500", 500, "요청을 처리하지 못했어요"]])("reports %s inline", async (code, status, copy) => {
  setup({ guests: false });
  server.use(http.put("*/api/me/studio/design", () => HttpResponse.json({ code }, { status: Number(status) })));
  await tab("디자인");
  fireEvent.click(await screen.findByRole("button", { name: /리스닝 룸/u }));
  expect((await screen.findByRole("alert")).textContent).toContain(copy);
});

it("disables every card across tab remounts until the request settles", async () => {
  const { client } = setup({ guests: false });
  let done!: () => void;
  const response = new Promise<void>((resolve) => { done = resolve; });
  let puts = 0;
  server.use(http.put("*/api/me/studio/design", async () => { puts++; await response; return HttpResponse.json({ design: "listening" }); }));
  await tab("디자인");
  fireEvent.click(await screen.findByRole("button", { name: /리스닝 룸/u }));
  await waitFor(() => expect(puts).toBe(1));
  await tab("문 꾸미기"); await tab("디자인");
  try {
    for (const card of screen.getAllByRole("button").filter((button) => button.className === "studio-design-card")) expect(card).toHaveProperty("disabled", true);
    fireEvent.click(screen.getByRole("button", { name: /라이브 룸/u }));
    expect(puts).toBe(1);
  } finally { done(); }
  await waitFor(() => expect(client.isMutating()).toBe(0));
});

it("owner has a flagged announcement category while guest stays on Info", async () => {
  setup();
  fireEvent.click(screen.getByRole("tab", { name: t("management.tabs.announcements") }));
  expect(await screen.findByRole("button", { name: t("studioAnnouncement.create") })).toBeTruthy();
  expect(screen.getByText(t("studioAnnouncement.empty"))).toBeTruthy();
});
it("grouped owner navigation does not change the guest Info tab", async () => {
  setup({ owner: false });
  expect(screen.getAllByRole("tab")).toHaveLength(1);
  expect(screen.getByRole("tab", { name: t("computer.infoTab") })).toBeTruthy();
  expect(screen.queryByRole("tab", { name: t("management.tabs.announcements") })).toBeNull();
});
