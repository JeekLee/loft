// @vitest-environment jsdom
import { QueryClient, QueryClientProvider } from "@tanstack/react-query";
import { cleanup, fireEvent, render, screen, waitFor, within } from "@testing-library/react";
import { afterEach, describe, expect, it, vi } from "vitest";
import { blocksQueryKey } from "@/entities/block";
import { friendsQueryKey } from "@/entities/friend";
import { createWorld, WorldProvider } from "@/entities/world";
import { activeWindowStore } from "@/features/game-shell";
import { worldMessages as m } from "@/shared/api/mocks";
import { PeoplePanel } from "./PeoplePanel";
import { PersonPopover } from "./PersonPopover";

vi.mock("@/entities/avatar", () => ({ AvatarPreview: () => null, useAvatarManifest: () => ({ data: undefined }) }));
const flags = vi.hoisted(() => ({ features: { voice: true, perform: false, messages: true } }));
vi.mock("@/shared/config/features", () => flags);
const layout = vi.hoisted(() => ({ phone: false }));
vi.mock("@/shared/lib/media", () => ({ usePhoneLayout: () => layout.phone ? "portrait" : "desktop" }));
afterEach(() => { cleanup(); layout.phone = false; flags.features.messages = true; activeWindowStore.setState({ active: null }); });

function setup(target: "popover" | "panel", userId = "luna") {
  const world = createWorld({ now: () => 0 });
  world.connected(() => {});
  world.receive(m.snapshot({ seq: 1, selfUserId: "me", presences: [{ userId: "me", displayName: "나", tag: "0001" }, { userId: "luna", displayName: "루나", tag: "2620" }] }));
  const client = new QueryClient({ defaultOptions: { queries: { staleTime: Infinity, retry: false } } });
  client.setQueryData(friendsQueryKey, { friends: [], received: [], sent: [], acceptsRequests: true });
  client.setQueryData(blocksQueryKey, []);
  const close = vi.fn();
  render(<QueryClientProvider client={client}><WorldProvider world={world}>{target === "popover" ? <PersonPopover userId={userId} anchor={{ x: 200, y: 200 }} onClose={close} /> : <PeoplePanel />}</WorldProvider></QueryClientProvider>);
  return { close };
}

describe("✉ 쪽지 보내기 entry points (R22)", () => {
  it.each([false, true])("avatar popover phone=%s: name#tag, 친구 아님, first item opens the 쪽지함 on that person", async phone => {
    layout.phone = phone;
    const { close } = setup("popover");
    const dialog = screen.getByRole("dialog", { name: "루나#2620" });
    expect(within(dialog).getByText("친구 아님")).toBeTruthy();
    const first = within(dialog).getAllByRole("button").find(button => button.textContent !== "닫기")!;
    expect(first.textContent).toBe("✉ 쪽지 보내기");
    fireEvent.click(first);
    await waitFor(() => expect(activeWindowStore.getState().active).toEqual({ kind: "messages", conversationId: null, userId: "luna" }));
    expect(close).toHaveBeenCalled();
  });

  it("people ⋯ menu has the same first item; my own row has no menu", () => {
    setup("panel");
    fireEvent.click(screen.getByRole("button", { name: "루나 메뉴" }));
    const items = screen.getAllByRole("menuitem");
    expect(items[0]!.textContent).toBe("✉ 쪽지 보내기");
    fireEvent.click(items[0]!);
    expect(activeWindowStore.getState().active).toEqual({ kind: "messages", conversationId: null, userId: "luna" });
    expect(screen.queryByRole("button", { name: "나 메뉴" })).toBeNull();
  });

  it("never offers to message myself", () => {
    setup("popover", "me");
    expect(screen.queryByText("✉ 쪽지 보내기")).toBeNull();
  });

  it("flag off: no item and no 친구 아님 chip (R4)", () => {
    flags.features.messages = false;
    setup("popover");
    const dialog = screen.getByRole("dialog", { name: "루나#2620" });
    expect(within(dialog).queryByText("✉ 쪽지 보내기")).toBeNull();
    expect(within(dialog).queryByText("친구 아님")).toBeNull();
    expect(within(dialog).getAllByRole("button")[0]!.textContent).toBe("친구 신청");
  });

  it("flag off: the people ⋯ menu starts with the relationship action (R4)", () => {
    flags.features.messages = false;
    setup("panel");
    fireEvent.click(screen.getByRole("button", { name: "루나 메뉴" }));
    expect(screen.getAllByRole("menuitem")[0]!.textContent).toBe("친구 신청");
    expect(screen.queryByText("✉ 쪽지 보내기")).toBeNull();
  });
});
