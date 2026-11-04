// @vitest-environment jsdom
import { QueryClient, QueryClientProvider } from "@tanstack/react-query";
import { act, cleanup, renderHook, waitFor } from "@testing-library/react";
import { setupServer } from "msw/node";
import type { ReactNode } from "react";
import { afterAll, afterEach, beforeAll, describe, expect, it, vi } from "vitest";

import { setViewer, type Viewer, viewerQueryKey } from "@/entities/viewer";
import type { SocketClient } from "@/shared/api/realtime";
import { createIdentityMock, mockViewers } from "@/shared/api/mocks";

import { useRealtimeConnection } from "./realtime-connection";

const server = setupServer();

beforeAll(() => server.listen({ onUnhandledRequest: "error" }));
afterEach(() => {
  cleanup();
  server.resetHandlers();
});
afterAll(() => server.close());

function fakeClient() {
  const client = {
    connect: vi.fn(),
    disconnect: vi.fn(),
    onMessage: vi.fn(() => () => {}),
    onStatus: vi.fn(() => () => {}),
    onClockOffset: vi.fn(() => () => {}),
    send: vi.fn(),
  } satisfies SocketClient;
  return client;
}

function setup(viewer: Viewer | null) {
  server.use(...createIdentityMock({ viewer }).handlers);
  const queryClient = new QueryClient({ defaultOptions: { queries: { retry: false } } });
  const socket = fakeClient();
  const createClient = vi.fn(() => socket);
  const wrapper = ({ children }: { children: ReactNode }) => (
    <QueryClientProvider client={queryClient}>{children}</QueryClientProvider>
  );
  renderHook(() => useRealtimeConnection(createClient), { wrapper });
  return { queryClient, socket, createClient };
}

async function settled(queryClient: QueryClient) {
  await waitFor(() => expect(queryClient.getQueryState(viewerQueryKey)?.status).toBe("success"));
}

describe("useRealtimeConnection", () => {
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
});
