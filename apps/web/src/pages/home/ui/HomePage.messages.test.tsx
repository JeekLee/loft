// @vitest-environment jsdom
import { QueryClient, QueryClientProvider } from "@tanstack/react-query";
import { cleanup, render, screen, waitFor } from "@testing-library/react";
import { createMemoryRouter, RouterProvider } from "react-router";
import { afterEach, describe, expect, it, vi } from "vitest";
import { messageApi } from "@/entities/message";
import { myStudioQueryKey } from "@/entities/studio";
import { setViewer } from "@/entities/viewer";
import { createWorld, WorldProvider } from "@/entities/world";
import { mockViewers, worldMessages } from "@/shared/api/mocks";
import { HomePage } from "./HomePage";

vi.mock("@/shared/lib/telemetry", () => ({ recordClientEvent: vi.fn() }));
const flags = vi.hoisted(() => ({ features: { voice: false, perform: false, messages: true } }));
vi.mock("@/shared/config/features", () => flags);
afterEach(() => { cleanup(); vi.restoreAllMocks(); flags.features.messages = true; });

function renderHome() {
  const list = vi.spyOn(messageApi, "list").mockResolvedValue({ items: [], unreadConversations: 12, nextBefore: null });
  const client = new QueryClient({ defaultOptions: { queries: { staleTime: Infinity, retry: false } } });
  setViewer(client, mockViewers.onboarded({ name: "루나", tag: "0427" }));
  client.setQueryData(myStudioQueryKey, { studio: null, application: null });
  client.setQueryData(["me", "notifications"], { pages: [{ items: [], unreadCount: 0, nextBefore: null }], pageParams: [null] });
  client.setQueryData(["me", "notifications", "unread-studio"], { items: [], unreadCount: 0, nextBefore: null });
  const world = createWorld({ now: () => 0 });
  world.connected(() => {});
  world.receive(worldMessages.snapshot({ seq: 1, selfUserId: "u1", presences: [{ userId: "u1", displayName: "루나", tag: "0427" }] }));
  render(<QueryClientProvider client={client}><WorldProvider world={world}><RouterProvider router={createMemoryRouter([{ path: "/", element: <HomePage /> }])} /></WorldProvider></QueryClientProvider>);
  return { list };
}

describe("HomePage ✉ slot (R21, R4)", () => {
  it("flag on: ✉ sits left of the bell with the 9+ badge", async () => {
    renderHome();
    const envelope = await screen.findByRole("button", { name: "쪽지함 · 안 읽은 대화 12개" });
    await waitFor(() => expect(envelope.textContent).toBe("9+"));
    const actions = [...document.querySelector("[data-shell-actions]")!.children];
    const bell = screen.getByRole("button", { name: /^알림/ });
    expect(actions.indexOf(envelope)).toBeLessThan(actions.findIndex(node => node.contains(bell)));
  });

  it("flag off: no ✉ button, no window and no message request", async () => {
    flags.features.messages = false;
    const { list } = renderHome();
    await screen.findByRole("button", { name: /^알림/ });
    expect(screen.queryByRole("button", { name: /쪽지함/ })).toBeNull();
    expect(list).not.toHaveBeenCalled();
  });
});
