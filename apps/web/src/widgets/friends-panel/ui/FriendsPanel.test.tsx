// @vitest-environment jsdom
import { QueryClient, QueryClientProvider } from "@tanstack/react-query";
import { cleanup, fireEvent, render, screen, waitFor } from "@testing-library/react";
import { setupServer } from "msw/node";
import { afterAll, afterEach, beforeAll, expect, it, vi } from "vitest";
import { createModerationMock, createFriendsMock, mockFriendsSnapshot } from "@/shared/api/mocks";
import { FriendsPanel } from "@/widgets/friends-panel";
vi.mock("@/entities/avatar", () => ({ AvatarPreview: () => null, useAvatarManifest: () => ({ data: undefined }) }));
const server = setupServer();
beforeAll(() => server.listen({ onUnhandledRequest: "error" }));
afterEach(() => { cleanup(); server.resetHandlers(); });
afterAll(() => server.close());
function setup(snapshot?: ReturnType<typeof mockFriendsSnapshot>) {
  const mock = createFriendsMock(snapshot ? { snapshot } : {});
  server.use(...mock.handlers);
  render(<QueryClientProvider client={new QueryClient({ defaultOptions: { queries: { retry: false }, mutations: { retry: false } } })}><FriendsPanel now={() => 0} onVisit={vi.fn()} /></QueryClientProvider>);
  return mock;
}
it("shows location, hides requests until expanded and accepts a received request", async () => {
  const mock = setup();
  expect(await screen.findByText("접속 중 · 2F 민트의 작업실")).toBeTruthy();
  expect(screen.queryByText("별빛")).toBeNull();
  fireEvent.click(screen.getByRole("button", { name: /받은 신청 2 · 보낸 신청 1/u }));
  expect(screen.getByText("별빛")).toBeTruthy();
  fireEvent.click(screen.getAllByRole("button", { name: "수락" })[0]!);
  await waitFor(() => expect(mock.snapshot().received).toHaveLength(1));
  expect(screen.getByText("수락 기다리는 중")).toBeTruthy();
});
it("a friend performing live in their own studio says where, in the live colour", async () => {
  const snapshot = mockFriendsSnapshot();
  snapshot.friends[0] = { ...snapshot.friends[0]!, presence: { ...snapshot.friends[0]!.presence, performing: { floor: 3, slot: 2 } } };
  setup(snapshot);
  const row = await screen.findByText("3층 2번 작업실에서 공연 중");
  expect(row.className).toContain("text-live");
});
it("sends an exact handle and displays the result inline", async () => {
  setup();
  fireEvent.change(screen.getByRole("textbox"), { target: { value: "새벽노래#2620" } });
  fireEvent.click(screen.getByRole("button", { name: "신청" }));
  expect(await screen.findByText("새벽노래#2620에게 친구 신청을 보냈어요")).toBeTruthy();
});
it.each([
  ["SOC-001", "닉네임#태그 형식으로 입력해 주세요"],
  ["SOC-002", "그 닉네임#태그를 찾을 수 없어요"],
  ["SOC-003", "신청을 받지 않는 사람이에요"],
  ["SOC-004", "나에게는 친구 신청을 보낼 수 없어요"],
  ["SOC-005", "이미 친구인 사람이에요"],
  ["SOC-006", "친구는 200명까지 둘 수 있어요"],
  ["SOC-007", "보낸 신청이 너무 많아요. 기다리는 신청을 정리해 주세요"],
  ["SOC-008", "잠시 후 다시 신청해 주세요"],
  ["COM-500", "연결하지 못했어요. 잠시 후 다시 시도해 주세요"],
])("shows %s inline without discarding the handle", async (code, copy) => {
  server.use(...createFriendsMock({ failures: { request: [{ status: 400, code }] } }).handlers);
  render(<QueryClientProvider client={new QueryClient({ defaultOptions: { queries: { retry: false } } })}><FriendsPanel now={() => 0} /></QueryClientProvider>);
  fireEvent.change(screen.getByRole("textbox"), { target: { value: "새벽노래#2620" } });
  fireEvent.click(screen.getByRole("button", { name: "신청" }));
  expect((await screen.findByRole("alert")).textContent).toBe(copy);
  expect((screen.getByRole("textbox") as HTMLInputElement).value).toBe("새벽노래#2620");
});
it("sending to a received requester becomes friends and shows the mutual result", async () => {
  setup();
  fireEvent.change(screen.getByRole("textbox"), { target: { value: "별빛#1204" } });
  fireEvent.click(screen.getByRole("button", { name: "신청" }));
  expect(await screen.findByText("별빛#1204님과 친구가 되었어요")).toBeTruthy();
});
it("shows the approved empty state and hides an empty request section", async () => {
  server.use(...createFriendsMock({ snapshot: { friends: [], received: [], sent: [], acceptsRequests: true } }).handlers);
  render(<QueryClientProvider client={new QueryClient()}><FriendsPanel now={() => 0} /></QueryClientProvider>);
  expect(await screen.findByText("아직 친구가 없어요. 닉네임#태그로 친구를 추가해 보세요.")).toBeTruthy();
  expect(screen.queryByRole("button", { name: /받은 신청/u })).toBeNull();
});
it("offers visit only for a studio owner, reuses injected visit and supports keyboard menu dismissal", async () => {
  const visit = vi.fn(); server.use(...createFriendsMock().handlers);
  render(<QueryClientProvider client={new QueryClient()}><FriendsPanel now={() => 0} onVisit={visit} /></QueryClientProvider>);
  await screen.findByText("접속 중 · 2F 민트의 작업실");
  expect(screen.getAllByRole("button", { name: "방문" })).toHaveLength(3);
  fireEvent.click(screen.getAllByRole("button", { name: "방문" })[0]!);
  expect(visit).toHaveBeenCalledWith(expect.objectContaining({ user: expect.objectContaining({ userId: "00000000-0000-4000-8000-000000000100" }) }));
  const trigger = screen.getByRole("button", { name: "솔 메뉴" });
  fireEvent.keyDown(trigger, { key: "ArrowDown" });
  expect(screen.queryByRole("menuitem", { name: "작업실 방문하기" })).toBeNull();
  fireEvent.keyDown(screen.getByRole("menu"), { key: "Escape" });
  expect(screen.queryByRole("menu")).toBeNull();
  expect(document.activeElement).toBe(trigger);
});

it("block uses the existing moderation mutation and refreshes friends", async () => {
  const friends = createFriendsMock();
  const moderation = createModerationMock({ onBlocked: friends.removeUser });
  server.use(...friends.handlers, ...moderation.handlers);
  render(<QueryClientProvider client={new QueryClient()}><FriendsPanel now={() => 0} /></QueryClientProvider>);
  await screen.findByText("접속 중 · 2F 민트의 작업실");
  fireEvent.click(screen.getByRole("button", { name: "민트 메뉴" }));
  fireEvent.click(screen.getByRole("menuitem", { name: "차단" }));
  await waitFor(() => expect(moderation.calls).toContain("PUT /api/me/blocks/00000000-0000-4000-8000-000000000100"));
  await waitFor(() => expect(friends.calls.filter((call) => call === "GET /api/friends")).toHaveLength(2));
  await waitFor(() => expect(screen.queryByRole("button", { name: "민트 메뉴" })).toBeNull());
});
it("desktop menu enters from either arrow and keeps composite keyboard navigation", async () => {
  setup(); await screen.findByText("접속 중 · 2F 민트의 작업실");
  const trigger = screen.getByRole("button", { name: "민트 메뉴" });
  fireEvent.keyDown(trigger, { key: "ArrowUp" });
  const menu = screen.getByRole("menu");
  const items = screen.getAllByRole("menuitem");
  expect(items.map((item) => item.tabIndex)).toEqual([-1, -1, -1]);
  expect(document.activeElement).toBe(items[2]);
  for (const [key, index] of [["ArrowDown", 0], ["ArrowUp", 2], ["Home", 0], ["End", 2]] as const) {
    fireEvent.keyDown(menu, { key }); expect(document.activeElement).toBe(items[index]);
  }
  fireEvent.keyDown(menu, { key: "Escape" }); expect(document.activeElement).toBe(trigger);
  fireEvent.keyDown(trigger, { key: "ArrowDown" });
  expect(document.activeElement).toBe(screen.getAllByRole("menuitem")[0]);
  fireEvent.keyDown(screen.getByRole("menu"), { key: "Tab" });
  expect(screen.queryByRole("menu")).toBeNull();
  fireEvent.keyDown(trigger, { key: "ArrowUp" });
  fireEvent.keyDown(screen.getByRole("menu"), { key: "Tab", shiftKey: true });
  expect(screen.queryByRole("menu")).toBeNull();
});
