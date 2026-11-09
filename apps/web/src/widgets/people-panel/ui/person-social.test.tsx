// @vitest-environment jsdom
import { QueryClient, QueryClientProvider } from "@tanstack/react-query";
import { act, cleanup, fireEvent, render, screen, within } from "@testing-library/react";
import { afterEach, describe, expect, it, vi } from "vitest";
import { blocksQueryKey } from "@/entities/block";
import { friendsQueryKey, type FriendsSnapshot } from "@/entities/friend";
import { createWorld, WorldProvider } from "@/entities/world";
import { worldMessages as m, createFriendsMock } from "@/shared/api/mocks";
import { features } from "@/shared/config/features";
import { PersonPopover } from "./PersonPopover";
import { PeoplePanel } from "./PeoplePanel";
vi.mock("@/entities/avatar", () => ({ AvatarPreview: () => null, useAvatarManifest: () => ({ data: undefined }) }));
const layout = vi.hoisted(() => ({ phone: false }));
vi.mock("@/shared/lib/media", () => ({ usePhoneLayout: () => layout.phone ? "portrait" : "desktop" }));
const enabled = features.friends;
afterEach(() => { cleanup(); Reflect.set(features, "friends", enabled); layout.phone = false; });
const user = createFriendsMock().snapshot().friends[0]!.user;
function setup(relation: string, popover = false) {
  const world = createWorld({ now: () => 0 });
  world.connected(() => {});
  world.receive(m.snapshot({ seq: 1, selfUserId: "me", presences: [{ userId: "me" }, { userId: user.userId, displayName: user.nickname, tag: user.tag }] }));
  const snapshot: FriendsSnapshot = { friends: [], received: [], sent: [], acceptsRequests: true };
  if (relation === "friend") snapshot.friends.push({ ...createFriendsMock().snapshot().friends[0]!, user });
  if (relation === "sent" || relation === "received") snapshot[relation].push({ user, createdAt: "2026-11-09T00:00:00Z" });
  const client = new QueryClient({ defaultOptions: { queries: { staleTime: Infinity, retry: false } } });
  client.setQueryData(friendsQueryKey, snapshot); client.setQueryData(blocksQueryKey, []);
  const close = vi.fn();
  render(<QueryClientProvider client={client}><WorldProvider world={world}>{popover ? <PersonPopover userId={user.userId} anchor={{ x: 200, y: 200 }} onClose={close} /> : <PeoplePanel />}</WorldProvider></QueryClientProvider>);
  return { world, close };
}
describe("person relationship actions", () => {
  it.each([["none", "친구 신청", null], ["friend", "친구 끊기", "친구"], ["sent", "신청 취소", "신청 보냄"], ["received", "수락", null]] as const)("people %s", (relation, action, chip) => {
    setup(relation);
    if (chip) expect(screen.getByText(chip)).toBeTruthy();
    fireEvent.click(screen.getByRole("button", { name: `${user.nickname} 메뉴` }));
    expect(screen.getAllByRole("menuitem")[0]?.textContent).toBe(action);
    expect(screen.getByRole("menuitem", { name: "차단" })).toBeTruthy();
  });
  it.each([false, true])("popover/sheet phone=%s shares friend rules", phone => {
    layout.phone = phone; setup("friend", true);
    const dialog = screen.getByRole("dialog");
    expect(within(dialog).getByText("친구")).toBeTruthy();
    expect(within(dialog).getByRole("button", { name: "친구 끊기" })).toBeTruthy();
    expect(within(dialog).getByRole("button", { name: "작업실 방문하기" })).toBeTruthy();
    expect(within(dialog).getByRole("button", { name: "신고" })).toBeTruthy();
    expect(within(dialog).getByText("같은 층 · 1F")).toBeTruthy();
  });
  it.each([[false, "none", "친구 신청"], [true, "none", "친구 신청"], [false, "sent", "신청 취소"], [true, "sent", "신청 취소"], [false, "received", "수락"], [true, "received", "수락"]] as const)("phone %s relation %s", (phone, relation, action) => {
    layout.phone = phone; setup(relation, true);
    expect(within(screen.getByRole("dialog")).getAllByRole("button")[0]?.textContent).toBe(action);
  });
  it("off flag retains the moderation-only menu and no relation chip", () => {
    Reflect.set(features, "friends", false); setup("friend");
    expect(screen.queryByText("친구")).toBeNull();
    fireEvent.click(screen.getByRole("button", { name: `${user.nickname} 메뉴` }));
    expect(screen.queryByRole("menuitem", { name: "친구 끊기" })).toBeNull();
  });
  it("closes when the person leaves", () => {
    const { world, close } = setup("none", true);
    act(() => world.receive(m.left({ seq: 2 }, user.userId)));
    expect(close).toHaveBeenCalled();
  });
});
