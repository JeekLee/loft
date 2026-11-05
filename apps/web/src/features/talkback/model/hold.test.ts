import { describe, expect, it, vi } from "vitest";

import { MicLeaseRestoreError, type MicLeaseResult } from "@/entities/voice";

import { createTalkbackHold } from "./hold";

describe("talkback lease controller", () => {
  it("releases a lease arriving after stage teardown without reasserting the server/UI hold", async () => {
    let complete!: (lease: { result: "on"; release(): Promise<void> }) => void;
    const acquire = vi.fn(
      () =>
        new Promise<{ result: "on"; release(): Promise<void> }>((done) => {
          complete = done;
        }),
    );
    const send = vi.fn();
    const release = vi.fn(async () => {});
    const hold = createTalkbackHold({ acquire, send, feedback: vi.fn() });
    hold.press();
    hold.press();
    hold.release();
    complete({ result: "on", release });
    await hold.settled();
    expect(acquire).toHaveBeenCalledTimes(1);
    expect(send.mock.calls).toEqual([[true], [false]]);
    expect(release).toHaveBeenCalledTimes(1);
  });
  it.each(["denied", "unavailable", "error"] as const)(
    "releases server hold and reports %s capture failure",
    async (result: MicLeaseResult) => {
      const feedback = vi.fn();
      const send = vi.fn();
      const release = vi.fn(async () => {});
      const hold = createTalkbackHold({ acquire: async () => ({ result, release }), send, feedback });
      hold.press();
      await hold.settled();
      hold.release();
      expect(send.mock.calls).toEqual([[true], [false]]);
      expect(release).toHaveBeenCalledTimes(1);
      expect(feedback).toHaveBeenCalledWith(result, "enable");
    },
  );
  it("handles rejected acquisition and failed restoration explicitly", async () => {
    const feedback = vi.fn();
    const send = vi.fn();
    const acquire = vi
      .fn()
      .mockRejectedValueOnce(new Error("capture failed"))
      .mockResolvedValueOnce({
        result: "on",
        release: async () => {
          throw new Error("restore failed");
        },
      });
    const hold = createTalkbackHold({ acquire, send, feedback });
    hold.press();
    await hold.settled();
    expect(feedback).toHaveBeenCalledWith("error", "enable");
    hold.press();
    await hold.settled();
    hold.release();
    await hold.settled();
    expect(feedback).toHaveBeenCalledWith("error", "restore");
    expect(send.mock.calls).toEqual([[true], [false], [true], [false]]);
  });
});

it("preserves permission-specific feedback when restoration returns a typed failure", async () => {
  const feedback = vi.fn();
  const hold = createTalkbackHold({
    acquire: async () => ({ result: "on", release: async () => { throw new MicLeaseRestoreError("denied"); } }),
    send: () => {}, feedback,
  });
  hold.press(); await hold.settled(); hold.release(); await hold.settled();
  expect(feedback).toHaveBeenCalledWith("denied", "restore");
});
