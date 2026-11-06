// @vitest-environment jsdom
import { QueryClient, QueryClientProvider } from "@tanstack/react-query";
import { act, cleanup, renderHook, waitFor } from "@testing-library/react";
import { setupServer } from "msw/node";
import type { ReactNode } from "react";
import { afterAll, afterEach, beforeAll, describe, expect, it, vi } from "vitest";

import { useConnectionStore } from "@/entities/connection";
import { myStudioQueryKey } from "@/entities/studio";
import { setViewer, type Viewer, viewerQueryKey } from "@/entities/viewer";
import type { Voice } from "@/entities/voice";
import { createWorld } from "@/entities/world";
import type { SocketClient, SocketRejection, SocketStatus } from "@/shared/api/realtime";
import { createIdentityMock, mockViewers, worldMessages } from "@/shared/api/mocks";

import type { AppPlayback } from "./playback-binding";
import { useRealtimeConnection } from "./realtime-connection";

const server = setupServer();

beforeAll(() => server.listen({ onUnhandledRequest: "error" }));
afterEach(() => {
  cleanup();
  vi.restoreAllMocks();
  server.resetHandlers();
});
afterAll(() => server.close());

function fakeClient() {
  const client = {
    connect: vi.fn(),
    disconnect: vi.fn(),
    onMessage: vi.fn(() => () => {}),
    onStatus: vi.fn((handler: (status: SocketStatus) => void) => {
      status.add(handler);
      return () => status.delete(handler);
    }),
    onClockOffset: vi.fn(() => () => {}),
    resume: vi.fn(),
    onRejected: vi.fn((handler: (reason: SocketRejection) => void) => {
      rejected.add(handler);
      return () => rejected.delete(handler);
    }),
    send: vi.fn(),
  } satisfies SocketClient;
  const rejected = new Set<(reason: SocketRejection) => void>();
  const status = new Set<(status: SocketStatus) => void>();
  const emitStatus = (next: SocketStatus) => status.forEach((h) => h(next));
  const reject = (reason: SocketRejection) => {
    for (const handler of rejected) handler(reason);
  };
  return Object.assign(client, { reject, emitStatus });
}

function fakeVoice() {
  return {
    worldJoined: vi.fn(),
    worldOffline: vi.fn(),
    floorChanged: vi.fn(),
    receiveAudibleSet: vi.fn(),
    leave: vi.fn(),
  } satisfies Partial<Voice>;
}

function setup(viewer: Viewer | null, world = createWorld({ now: () => 0 }), voice: ReturnType<typeof fakeVoice> | null = null, playback: AppPlayback | null = null) {
  const identity = createIdentityMock({ viewer });
  server.use(...identity.handlers);
  const queryClient = new QueryClient({ defaultOptions: { queries: { retry: false } } });
  const socket = fakeClient();
  const createClient = vi.fn(() => socket);
  const wrapper = ({ children }: { children: ReactNode }) => (
    <QueryClientProvider client={queryClient}>{children}</QueryClientProvider>
  );
  const hook = renderHook(() => useRealtimeConnection(createClient, world, voice as unknown as Voice | null, playback), { wrapper });
  return { queryClient, socket, createClient, identity, world, hook };
}

async function settled(queryClient: QueryClient) {
  await waitFor(() => expect(queryClient.getQueryState(viewerQueryKey)?.status).toBe("success"));
}

describe("useRealtimeConnection", () => {
  it.each([false, true])("pagehide persisted=%s leaves only on intentional exit", async (persisted) => {
    const { socket } = setup(mockViewers.onboarded());
    await waitFor(() => expect(socket.connect).toHaveBeenCalledTimes(1));
    act(() => window.dispatchEvent(new PageTransitionEvent("pagehide", { persisted })));
    if (persisted) expect(socket.disconnect).not.toHaveBeenCalled();
    else expect(socket.disconnect).toHaveBeenCalledTimes(1);
  });

  it("sends visibility away state, rehydrates on return and keeps the hidden socket running", async () => {
    const { socket, hook } = setup(mockViewers.onboarded());
    await waitFor(() => expect(socket.connect).toHaveBeenCalledTimes(1));
    const visibility = vi.spyOn(document, "visibilityState", "get").mockReturnValue("visible");
    act(() => socket.emitStatus("open"));
    socket.send.mockClear();
    visibility.mockReturnValue("hidden");
    act(() => document.dispatchEvent(new Event("visibilitychange")));
    expect(socket.send).toHaveBeenLastCalledWith(expect.objectContaining({ body: { case: "setAway", value: expect.objectContaining({ away: true }) } }));
    expect(socket.disconnect).not.toHaveBeenCalled();
    act(() => { socket.emitStatus("closed"); socket.emitStatus("open"); });
    expect(socket.send).toHaveBeenLastCalledWith(expect.objectContaining({ body: { case: "setAway", value: expect.objectContaining({ away: true }) } }));
    socket.send.mockClear();
    visibility.mockReturnValue("visible");
    act(() => document.dispatchEvent(new Event("visibilitychange")));
    expect(socket.send.mock.calls.map(([m]) => m.body.case)).toEqual(["requestSnapshot", "setAway"]);
    expect(socket.send).toHaveBeenLastCalledWith(expect.objectContaining({ body: { case: "setAway", value: expect.objectContaining({ away: false }) } }));
    hook.unmount();
    socket.send.mockClear();
    act(() => document.dispatchEvent(new Event("visibilitychange")));
    expect(socket.send).not.toHaveBeenCalled();
  });

  it.each(["focus", "pageshow"])("repairs a missed visibilitychange on %s after a hidden reconnect", async (event) => {
    const visibility = vi.spyOn(document, "visibilityState", "get").mockReturnValue("hidden");
    const { socket, world, hook } = setup(mockViewers.onboarded());
    await waitFor(() => expect(socket.connect).toHaveBeenCalledTimes(1));
    act(() => { socket.emitStatus("open"); socket.emitStatus("closed"); socket.emitStatus("open"); });
    act(() => world.receive(worldMessages.snapshot({ seq: 1, selfUserId: "u1", presences: [] })));
    socket.send.mockClear();
    visibility.mockReturnValue("visible");
    act(() => window.dispatchEvent(new Event(event)));
    expect(socket.send).toHaveBeenCalledWith(expect.objectContaining({ body: { case: "setAway", value: expect.objectContaining({ away: false }) } }));
    hook.unmount();
    socket.send.mockClear();
    act(() => window.dispatchEvent(new Event(event)));
    expect(socket.send).not.toHaveBeenCalled();
  });

  it("reasserts current visibility after the join baseline, including a return while connecting", async () => {
    const visibility = vi.spyOn(document, "visibilityState", "get").mockReturnValue("hidden");
    const { socket, world } = setup(mockViewers.onboarded());
    await waitFor(() => expect(socket.connect).toHaveBeenCalledTimes(1));
    act(() => document.dispatchEvent(new Event("visibilitychange")));
    visibility.mockReturnValue("visible");
    act(() => document.dispatchEvent(new Event("visibilitychange")));
    act(() => socket.emitStatus("open"));
    socket.send.mockClear();
    act(() => world.receive(worldMessages.snapshot({ seq: 1, selfUserId: "u1", presences: [] })));
    expect(socket.send).toHaveBeenLastCalledWith(expect.objectContaining({ body: { case: "setAway", value: expect.objectContaining({ away: false }) } }));
  });

  it("coalesces visible/pageshow/focus into one return and ignores hidden return events", async () => {
    const visibility = vi.spyOn(document, "visibilityState", "get").mockReturnValue("hidden");
    const recover = vi.fn();
    const session = { setChannel: vi.fn(), receive: vi.fn(), worldJoined: vi.fn(), clockOffsetChanged: vi.fn(),
      visibilityChanged: vi.fn((visible: boolean) => { if (visible) recover("visible"); }) };
    const playback = { session, requester: { attach: () => () => {} } } as unknown as AppPlayback;
    const { socket } = setup(mockViewers.onboarded(), undefined, null, playback);
    await waitFor(() => expect(socket.connect).toHaveBeenCalledTimes(1));
    act(() => socket.emitStatus("open")); socket.send.mockClear();
    act(() => { window.dispatchEvent(new Event("pageshow")); window.dispatchEvent(new Event("focus")); });
    expect(socket.send).not.toHaveBeenCalled();
    expect(recover).not.toHaveBeenCalled();
    visibility.mockReturnValue("visible");
    act(() => { document.dispatchEvent(new Event("visibilitychange")); window.dispatchEvent(new Event("pageshow")); window.dispatchEvent(new Event("focus")); });
    expect(socket.send.mock.calls.map(([m]) => m.body.case)).toEqual(["requestSnapshot", "setAway"]);
    expect(recover).toHaveBeenCalledTimes(1);
    act(() => { socket.emitStatus("closed"); visibility.mockReturnValue("hidden"); document.dispatchEvent(new Event("visibilitychange")); });
    socket.send.mockClear(); visibility.mockReturnValue("visible");
    act(() => window.dispatchEvent(new Event("focus")));
    expect(recover).toHaveBeenCalledTimes(2); // Local recovery does not wait for the reconnect.
    expect(socket.send).not.toHaveBeenCalled();
  });

  it("does not connect before login", async () => {
    const { queryClient, createClient } = setup(null);

    await settled(queryClient);

    expect(createClient).not.toHaveBeenCalled();
  });

  it("does not connect before onboarding", async () => {
    const { queryClient, createClient } = setup(mockViewers.pendingOnboarding());

    await settled(queryClient);

    expect(createClient).not.toHaveBeenCalled();
  });

  it("connects once the viewer is logged in and onboarded", async () => {
    const { socket } = setup(mockViewers.onboarded());

    await waitFor(() => expect(socket.connect).toHaveBeenCalledTimes(1));
  });

  it("connects after onboarding completes", async () => {
    const { queryClient, socket } = setup(mockViewers.pendingOnboarding());
    await settled(queryClient);

    act(() => setViewer(queryClient, mockViewers.onboarded()));

    await waitFor(() => expect(socket.connect).toHaveBeenCalledTimes(1));
  });

  it("disconnects on logout", async () => {
    const { queryClient, socket } = setup(mockViewers.onboarded());
    await waitFor(() => expect(socket.connect).toHaveBeenCalled());

    act(() => setViewer(queryClient, null));

    await waitFor(() => expect(socket.disconnect).toHaveBeenCalledTimes(1));
  });

  it.each<SocketRejection>(["unauthenticated", "handshake_failed"])(
    "re-checks the session on %s and disconnects when it is gone",
    async (reason) => {
      const { queryClient, socket, identity } = setup(mockViewers.onboarded());
      await waitFor(() => expect(socket.connect).toHaveBeenCalledTimes(1));
      await settled(queryClient);
      identity.setViewer(null);

      act(() => socket.reject(reason));

      await waitFor(() => expect(queryClient.getQueryData(viewerQueryKey)).toBeNull());
      await waitFor(() => expect(socket.disconnect).toHaveBeenCalledTimes(1));
    },
  );

  it("resumes (with backoff) after a 4401 when the re-check finds the viewer still onboarded (review U5 M3, N1)", async () => {
    const { queryClient, socket } = setup(mockViewers.onboarded());
    await waitFor(() => expect(socket.connect).toHaveBeenCalledTimes(1));
    await settled(queryClient);

    act(() => socket.reject("unauthenticated"));

    await waitFor(() => expect(socket.resume).toHaveBeenCalledTimes(1));
    expect(socket.connect).toHaveBeenCalledTimes(1);
    expect(socket.disconnect).not.toHaveBeenCalled();
  });

  it("does not reconnect after a 4401 when the viewer is gone", async () => {
    const { queryClient, socket, identity } = setup(mockViewers.onboarded());
    await waitFor(() => expect(socket.connect).toHaveBeenCalledTimes(1));
    await settled(queryClient);
    identity.setViewer(null);

    act(() => socket.reject("unauthenticated"));

    await waitFor(() => expect(socket.disconnect).toHaveBeenCalledTimes(1));
    expect(socket.connect).toHaveBeenCalledTimes(1);
    expect(socket.resume).not.toHaveBeenCalled();
  });

  it("joins the world when the socket opens and resets it when the socket stops", async () => {
    const { socket, world, queryClient } = setup(mockViewers.onboarded());
    await waitFor(() => expect(socket.connect).toHaveBeenCalledTimes(1));

    act(() => socket.emitStatus("open"));
    expect(socket.send).toHaveBeenCalledWith(expect.objectContaining({ body: expect.objectContaining({ case: "joinWorld" }) }));
    expect(world.store.getState().status).toBe("joining");

    act(() => setViewer(queryClient, null));
    await waitFor(() => expect(socket.disconnect).toHaveBeenCalledTimes(1));
    expect(world.store.getState().status).toBe("idle");
    expect(socket.onMessage).toHaveBeenCalled();
  });
});

describe("useRealtimeConnection: 4409 replaced (another tab took over, R27)", () => {
  afterEach(() => useConnectionStore.setState({ replaced: null }));

  it("records the takeover without re-checking the session or reconnecting", async () => {
    const { queryClient, socket } = setup(mockViewers.onboarded());
    await waitFor(() => expect(socket.connect).toHaveBeenCalledTimes(1));
    await settled(queryClient);
    const fetches = queryClient.getQueryState(viewerQueryKey)?.dataUpdateCount;

    act(() => socket.reject("replaced"));

    expect(useConnectionStore.getState().replaced).toEqual({ useHere: expect.any(Function) });
    expect(socket.resume).not.toHaveBeenCalled();
    expect(queryClient.getQueryState(viewerQueryKey)?.dataUpdateCount).toBe(fetches);
  });

  it("'use here' resumes the socket (the server then moves the session to this tab) and clears the notice", async () => {
    const { socket } = setup(mockViewers.onboarded());
    await waitFor(() => expect(socket.connect).toHaveBeenCalledTimes(1));
    act(() => socket.reject("replaced"));

    act(() => useConnectionStore.getState().replaced?.useHere());

    expect(socket.resume).toHaveBeenCalledTimes(1);
    expect(useConnectionStore.getState().replaced).toBeNull();
  });

  it("forgets the takeover when the socket stops (logout)", async () => {
    const { queryClient, socket } = setup(mockViewers.onboarded());
    await waitFor(() => expect(socket.connect).toHaveBeenCalledTimes(1));
    act(() => socket.reject("replaced"));

    act(() => setViewer(queryClient, null));

    await waitFor(() => expect(socket.disconnect).toHaveBeenCalledTimes(1));
    expect(useConnectionStore.getState().replaced).toBeNull();
  });

  it("a live StudioNotice refetches the viewer's studio (M4: the home notice cards read it)", async () => {
    const { queryClient, socket, world } = setup(mockViewers.onboarded());
    await waitFor(() => expect(socket.connect).toHaveBeenCalledTimes(1));
    const invalidate = vi.spyOn(queryClient, "invalidateQueries");
    act(() => world.receive(worldMessages.studioNotice({ noticeId: "n1", kind: 1 })));
    expect(invalidate).toHaveBeenCalledWith({ queryKey: myStudioQueryKey });
  });
});

describe("useRealtimeConnection: voice (M3 V6)", () => {
  afterEach(() => useConnectionStore.setState({ replaced: null }));

  it("starts voice only after the world join succeeds", async () => {
    const voice = fakeVoice();
    const { socket, world } = setup(mockViewers.onboarded(), undefined, voice);
    await waitFor(() => expect(socket.connect).toHaveBeenCalledTimes(1));
    act(() => socket.emitStatus("open"));
    expect(voice.worldJoined).not.toHaveBeenCalled();
    act(() => world.receive(worldMessages.snapshot({ seq: 1, selfUserId: "u1", presences: [] })));
    expect(voice.worldJoined).toHaveBeenCalledWith("u1");
  });

  it("leaves voice on a 4409 takeover", async () => {
    const voice = fakeVoice();
    const { socket } = setup(mockViewers.onboarded(), undefined, voice);
    await waitFor(() => expect(socket.connect).toHaveBeenCalledTimes(1));
    act(() => socket.reject("replaced"));
    expect(voice.leave).toHaveBeenCalled();
  });

  it.each(["logout", "unmount"])("leaves voice on %s", async (how) => {
    const voice = fakeVoice();
    const { socket, queryClient, hook } = setup(mockViewers.onboarded(), undefined, voice);
    await waitFor(() => expect(socket.connect).toHaveBeenCalledTimes(1));
    voice.leave.mockClear();
    if (how === "logout") act(() => setViewer(queryClient, null));
    else hook.unmount();
    await waitFor(() => expect(voice.leave).toHaveBeenCalled());
  });
});

