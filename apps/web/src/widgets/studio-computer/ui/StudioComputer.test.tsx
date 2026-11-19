// @vitest-environment jsdom
import { QueryClient, QueryClientProvider } from "@tanstack/react-query";
import { act, cleanup, fireEvent, render, screen, waitFor, within } from "@testing-library/react";
import { StudioKind } from "@loft/protocol";
import { http, HttpResponse } from "msw";
import { setupServer } from "msw/node";
import { afterAll, afterEach, beforeAll, expect, it, vi } from "vitest";
import { createWorld, WorldProvider } from "@/entities/world";
import { activeWindowStore, openComputer } from "@/features/game-shell";
import { createStudioMock, createPlaybackMock, worldMessages as m } from "@/shared/api/mocks";
import { t } from "@/shared/lib/i18n";
import { StudioComputer } from "./StudioComputer";
const flags = vi.hoisted(() => ({ studioEvents: false }));
vi.mock("@/shared/config/features", () => ({ features: flags }));
const server = setupServer();
beforeAll(() => server.listen({ onUnhandledRequest: "error" }));
afterEach(() => { cleanup(); flags.studioEvents = false; server.resetHandlers(); activeWindowStore.setState({ active: null }); });
afterAll(() => server.close());
function setup(owner = "self", kind = StudioKind.ALLOCATED, deleted = false, infoError = false) {
  const mock = createStudioMock({ self: { userId: owner, name: deleted ? null : "루나", tag: deleted ? null : "1234" }, studio: { name: "달빛", floor: 2, slot: 3 } });
  server.use(...mock.handlers, ...createPlaybackMock().handlers);
  if (infoError) server.use(http.get("*/api/studios/:id", () => HttpResponse.json({ code: "COM-404" }, { status: 404 })));
  const world = createWorld({ now: () => 0 });
  world.connected(() => {});
  world.receive(m.snapshot({ selfUserId: "self", presences: [{ userId: "self", displayName: "솔" }], studio: { studioId: kind === StudioKind.PUBLIC ? "public-1" : "studio-1", name: "달빛", ownerUserId: owner, kind, floorId: "2", slot: 3 } }));
  openComputer();
  const queryClient = new QueryClient({ defaultOptions: { queries: { retry: false } } });
  render(<QueryClientProvider client={queryClient}><WorldProvider world={world}><StudioComputer /></WorldProvider></QueryClientProvider>);
  return { world, queryClient };
}
it("owner sees management with rename, lock, D and return confirmation", async () => {
  setup();
  expect(await screen.findByRole("dialog", { name: "작업실 관리" })).toBeTruthy();
  expect(screen.getAllByRole("tab")).toHaveLength(8);
  const name = await screen.findByLabelText(t("computer.renameLabel"));
  fireEvent.change(name, { target: { value: "새 이름" } });
  fireEvent.click(screen.getByRole("button", { name: t("studio.owner.rename.submit") }));
  await screen.findByText(t("studio.owner.rename.done", { name: "새 이름" }));
  expect(await screen.findByRole("slider")).toBeTruthy();
  fireEvent.click(screen.getByRole("button", { name: t("computer.giveBack") }));
  expect(within(screen.getByRole("dialog", { name: t("studio.owner.giveBack.title") })).getAllByRole("button", { name: /^(취소|닫기)$/ })).toHaveLength(1);
  const cancel = await screen.findByRole("button", { name: t("computer.cancel") });
  expect(document.activeElement).toBe(cancel);
  fireEvent.keyDown(document, { key: "Escape" });
  expect(screen.queryByRole("dialog", { name: t("studio.owner.giveBack.title") })).toBeNull();
  fireEvent.click(screen.getByRole("button", { name: t("computer.giveBack") }));
  fireEvent.click(screen.getByRole("button", { name: t("computer.confirmReturn") }));
  await waitFor(() => expect(screen.queryByRole("dialog")).toBeNull());
});
it("non-owner sees owner identity, live name/lock/people, and closes with room", async () => {
  const { world } = setup("other");
  expect(await screen.findByText("루나#1234")).toBeTruthy();
  expect(screen.getByRole("dialog", { name: "작업실 정보" })).toBeTruthy();
  expect(screen.queryByRole("textbox")).toBeNull();
  expect(document.querySelector(".game-window-grouped-nav")).toBeNull();
  expect(screen.getAllByRole("tab")).toHaveLength(1);
  act(() => world.receive(m.studioUpdated({ studioId: "studio-1", seq: 1 }, { studioId: "studio-1", name: "변경됨", locked: true, ownerUserId: "other" })));
  act(() => world.receive(m.joined({ studioId: "studio-1", seq: 2 }, { userId: "new", displayName: "새 사람" })));
  expect(screen.getByText("새 사람")).toBeTruthy();
  act(() => world.store.setState({ people: {} }));
  expect(screen.getByRole("heading", { name: "변경됨" })).toBeTruthy();
  expect(screen.getByText("안에 있는 사람 · 0명")).toBeTruthy();
  act(() => world.store.setState({ studio: null }));
  expect(screen.queryByRole("dialog")).toBeNull();
  expect(activeWindowStore.getState().active).toBeNull();
});
it("public studio is info even with matching owner id", async () => {
  setup("self", StudioKind.PUBLIC);
  expect(await screen.findByText("공개 작업실 · 관리자 관리")).toBeTruthy();
  expect(screen.queryByRole("textbox")).toBeNull();
});
it("deleted owner has explicit fallback", async () => {
  setup("other", StudioKind.ALLOCATED, true);
  expect(await screen.findByText("탈퇴한 사용자")).toBeTruthy();
});
it("lock, change password, unlock and delay save use existing endpoints", async () => {
  const { world } = setup();
  const password = await screen.findByLabelText(t("studio.owner.lock.newPassword"));
  expect(screen.getByRole("button", { name: "잠금 설정" }).textContent).toBe("잠금 설정");
  expect(screen.queryByRole("button", { name: "잠그기" })).toBeNull();
  fireEvent.change(password, { target: { value: "1234" } });
  fireEvent.click(screen.getByRole("button", { name: t("computer.lockSet") }));
  await screen.findByText(t("studio.owner.lock.lockedDone"));
  act(() => world.store.setState({ studio: { ...world.store.getState().studio!, locked: true, name: "外部変更" } }));
  expect(screen.queryByRole("heading", { name: "外部変更" })).toBeNull();
  expect((screen.getByLabelText(t("computer.renameLabel")) as HTMLInputElement).value).toBe("外部変更");
  fireEvent.change(password, { target: { value: "5678" } });
  fireEvent.click(screen.getByRole("button", { name: t("studio.owner.lock.change") }));
  await screen.findByText(t("studio.owner.lock.changedDone"));
  expect((password as HTMLInputElement).value).toBe("");
  fireEvent.click(screen.getByRole("button", { name: t("computer.unlock") }));
  await screen.findByText(t("studio.owner.lock.unlockedDone"));
  fireEvent.change(await screen.findByRole("slider"), { target: { value: "800" } });
  fireEvent.click(screen.getByRole("button", { name: t("settings.studio.delay.save") }));
  await screen.findByText(t("settings.studio.delay.saved", { seconds: "0.80" }));
});

it("request errors stay in the window and stale ownership removes controls", async () => {
  setup();
  const name = await screen.findByLabelText(t("computer.renameLabel"));
  server.use(http.put("*/api/me/studio/name", () => HttpResponse.json({ code: "COM-500" }, { status: 500 })));
  fireEvent.click(screen.getByRole("button", { name: t("studio.owner.rename.submit") }));
  expect(await screen.findByRole("alert")).toBeTruthy();
  fireEvent.change(name, { target: { value: "retry" } });
  server.use(http.put("*/api/me/studio/name", () => HttpResponse.json({ code: "STU-012" }, { status: 403 })), http.get("*/api/me/studio", () => HttpResponse.json({ studio: null, application: null })));
  fireEvent.click(screen.getByRole("button", { name: t("studio.owner.rename.submit") }));
  await waitFor(() => expect(screen.queryByRole("textbox")).toBeNull());
  expect(screen.getByRole("alert")).toBeTruthy();
});
it("lock, D and return failures keep the actionable form and confirmation open", async () => {
  setup();
  const fail = () => HttpResponse.json({ code: "COM-429" }, { status: 429 });
  server.use(http.put("*/api/me/studio/lock", fail), http.put("*/api/studios/:id/playback/delay", fail), http.post("*/api/me/studio/return", fail));
  fireEvent.change(await screen.findByLabelText(t("studio.owner.lock.newPassword")), { target: { value: "1234" } });
  fireEvent.click(screen.getByRole("button", { name: t("computer.lockSet") }));
  await screen.findByRole("alert");
  fireEvent.change(await screen.findByRole("slider"), { target: { value: "850" } });
  fireEvent.click(screen.getByRole("button", { name: t("settings.studio.delay.save") }));
  await waitFor(() => expect(screen.getAllByRole("alert")).toHaveLength(2));
  fireEvent.click(screen.getByRole("button", { name: t("computer.giveBack") }));
  fireEvent.click(screen.getByRole("button", { name: t("computer.confirmReturn") }));
  expect(await screen.findByRole("dialog", { name: t("studio.owner.giveBack.title") })).toBeTruthy();
  await within(screen.getByRole("dialog", { name: t("studio.owner.giveBack.title") })).findByRole("alert");
});
it("ownership is reevaluated without reopening", async () => {
  const { world } = setup();
  await screen.findByRole("textbox");
  act(() => world.store.setState({ studio: { ...world.store.getState().studio!, ownerUserId: "other" } }));
  expect(await screen.findByRole("dialog", { name: "작업실 정보" })).toBeTruthy();
  expect(screen.queryByRole("textbox")).toBeNull();
});

it("info failure stays read-only with an inline error", async () => {
  setup("other", StudioKind.ALLOCATED, false, true);
  expect(await screen.findByRole("alert")).toBeTruthy();
  expect(screen.queryByRole("textbox")).toBeNull();
});

it("computer validates passwords and removes a saved secret from the mutation cache", async () => {
  const { queryClient } = setup();
  const password = await screen.findByLabelText(t("studio.owner.lock.newPassword"));
  fireEvent.change(password, { target: { value: "123" } });
  fireEvent.click(screen.getByRole("button", { name: t("computer.lockSet") }));
  expect(await screen.findByText(t("studio.issue.password.tooShort", { min: 4 }))).toBeTruthy();
  fireEvent.change(password, { target: { value: "쉿-비밀-7319" } });
  fireEvent.click(screen.getByRole("button", { name: t("computer.lockSet") }));
  await screen.findByText(t("studio.owner.lock.lockedDone"));
  await waitFor(() => expect(queryClient.getMutationCache().getAll().map((mutation) => mutation.state.variables)).not.toContain("쉿-비밀-7319"));
  expect((password as HTMLInputElement).value).toBe("");
});

it("events flag moves notices under 알리기 and adds live 새 while off keeps eight tabs", async () => {
  flags.studioEvents = true;
  server.use(http.get("*/api/me/studio/gatherings", () => HttpResponse.json({ items: [{ id: "live", state: "LIVE", startsAt: "2026-11-19T12:00:00Z", endsAt: "2026-11-19T14:00:00Z" }], serverNow: "2026-11-19T13:00:00Z", nextChangeAt: null })));
  setup();
  expect(await screen.findByRole("tab", { name: "이벤트 새" })).toBeTruthy();
  expect(screen.getAllByRole("tab")).toHaveLength(9);
  expect(screen.getByText("알리기")).toBeTruthy();
  expect(screen.getByRole("tab", { name: "공지" }).className).not.toContain("game-window-category-label");
});
