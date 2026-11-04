import { beforeEach, describe, expect, it } from "vitest";

import { bindConnectionStore, useConnectionStore } from "./connection.store";

type Listener<T> = (value: T) => void;

/** Just the part of SocketClient the store binds to. */
function fakeClient() {
  const status: Listener<"connecting" | "open" | "closed">[] = [];
  const offset: Listener<number>[] = [];
  return {
    onStatus(h: Listener<"connecting" | "open" | "closed">) {
      status.push(h);
      return () => status.splice(status.indexOf(h), 1);
    },
    onClockOffset(h: Listener<number>) {
      offset.push(h);
      return () => offset.splice(offset.indexOf(h), 1);
    },
    emitStatus: (s: "connecting" | "open" | "closed") => status.forEach((h) => h(s)),
    emitOffset: (o: number) => offset.forEach((h) => h(o)),
  };
}

describe("useConnectionStore", () => {
  beforeEach(() => {
    useConnectionStore.setState(useConnectionStore.getInitialState(), true);
  });

  it("starts closed with no clock offset", () => {
    expect(useConnectionStore.getState()).toMatchObject({ status: "closed", clockOffsetMs: null });
  });

  it("follows status transitions connecting → open → closed", () => {
    const { setStatus } = useConnectionStore.getState();

    setStatus("connecting");
    expect(useConnectionStore.getState().status).toBe("connecting");
    setStatus("open");
    expect(useConnectionStore.getState().status).toBe("open");
    setStatus("closed");
    expect(useConnectionStore.getState().status).toBe("closed");
  });

  it("updates the clock offset and keeps it across a disconnect", () => {
    const { setClockOffset, setStatus } = useConnectionStore.getState();

    setClockOffset(120);
    expect(useConnectionStore.getState().clockOffsetMs).toBe(120);
    setClockOffset(-35);
    expect(useConnectionStore.getState().clockOffsetMs).toBe(-35);
    setStatus("closed");
    expect(useConnectionStore.getState().clockOffsetMs).toBe(-35);
  });

  it("mirrors a socket client's status and offset until unbound", () => {
    const client = fakeClient();
    const unbind = bindConnectionStore(client);

    client.emitStatus("connecting");
    client.emitStatus("open");
    client.emitOffset(890);
    expect(useConnectionStore.getState()).toMatchObject({ status: "open", clockOffsetMs: 890 });

    unbind();
    client.emitStatus("closed");
    client.emitOffset(1);
    expect(useConnectionStore.getState()).toMatchObject({ status: "open", clockOffsetMs: 890 });
  });
});
