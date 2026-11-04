import { create } from "zustand";

import type { SocketClient, SocketStatus } from "@/shared/api/realtime";

export type ConnectionState = {
  status: SocketStatus;
  /** `serverClock - clientClock` in ms, `null` until the first valid Pong. */
  clockOffsetMs: number | null;
  /**
   * Set while another tab of the same user holds the world (socket closed with 4409); `useHere()` reconnects
   * this tab, which takes it back. `null` otherwise.
   */
  replaced: { useHere: () => void } | null;
  setStatus(status: SocketStatus): void;
  setClockOffset(offsetMs: number): void;
};

export const useConnectionStore = create<ConnectionState>()((set) => ({
  status: "closed",
  clockOffsetMs: null,
  replaced: null,
  setStatus: (status) => set({ status }),
  setClockOffset: (clockOffsetMs) => set({ clockOffsetMs }),
}));

export const useConnectionStatus = () => useConnectionStore((s) => s.status);
export const useClockOffset = () => useConnectionStore((s) => s.clockOffsetMs);
export const useReplacedConnection = () => useConnectionStore((s) => s.replaced);

/** Mirrors a socket client's status and clock offset into the store. Returns an unbind function. */
export function bindConnectionStore(client: Pick<SocketClient, "onStatus" | "onClockOffset">): () => void {
  const { setStatus, setClockOffset } = useConnectionStore.getState();
  const offStatus = client.onStatus(setStatus);
  const offOffset = client.onClockOffset(setClockOffset);
  return () => {
    offStatus();
    offOffset();
  };
}
