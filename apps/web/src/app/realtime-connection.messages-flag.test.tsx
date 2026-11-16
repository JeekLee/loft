// @vitest-environment jsdom
import { QueryClient, QueryClientProvider } from "@tanstack/react-query";
import { cleanup, renderHook, waitFor } from "@testing-library/react";
import type { ReactNode } from "react";
import { afterEach, expect, it, vi } from "vitest";
import { setViewer } from "@/entities/viewer";
import type { SocketClient } from "@/shared/api/realtime";
import { mockViewers } from "@/shared/api/mocks";
import { useRealtimeConnection } from "./realtime-connection";

const flags = vi.hoisted(() => ({ features: { voice: false, perform: false, messages: true } }));
vi.mock("@/shared/config/features", () => flags);
const binding = vi.hoisted(() => ({ bindMessagesSession: vi.fn(() => () => {}) }));
vi.mock("./messages-binding", () => binding);
afterEach(() => { cleanup(); binding.bindMessagesSession.mockClear(); flags.features.messages = true; });

function connect() {
  const client = new QueryClient({ defaultOptions: { queries: { retry: false, staleTime: Infinity } } });
  setViewer(client, mockViewers.onboarded({ name: "루나", tag: "0427" }));
  const socket = { connect: vi.fn(), disconnect: vi.fn(), onMessage: vi.fn(() => () => {}), onStatus: vi.fn(() => () => {}), onClockOffset: vi.fn(() => () => {}), resume: vi.fn(), onRejected: vi.fn(() => () => {}), send: vi.fn() } satisfies SocketClient;
  const createClient = vi.fn(() => socket);
  renderHook(() => useRealtimeConnection(createClient), { wrapper: ({ children }: { children: ReactNode }) => <QueryClientProvider client={client}>{children}</QueryClientProvider> });
  return { createClient };
}

it("binds MessagesChanged pushes to the cache when the messages flag is on (R11)", async () => {
  const { createClient } = connect();
  await waitFor(() => expect(createClient).toHaveBeenCalled());
  expect(binding.bindMessagesSession).toHaveBeenCalledTimes(1);
});

it("flag off: the socket never binds message pushes (R4, R31)", async () => {
  flags.features.messages = false;
  const { createClient } = connect();
  await waitFor(() => expect(createClient).toHaveBeenCalled());
  expect(binding.bindMessagesSession).not.toHaveBeenCalled();
});
