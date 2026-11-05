import { describe, expect, it, vi } from "vitest";

import { createTalkbackHold } from "./hold";

describe("talkback mic lease", () => {
  it("opens while held and restores off, even when permission resolves after release", async () => {
    let done!: () => void;
    const enable = vi.fn(
      () =>
        new Promise<void>((resolve) => {
          done = resolve;
        }),
    );
    const disable = vi.fn(async () => {});
    const send = vi.fn();
    const hold = createTalkbackHold({
      isOn: () => false,
      enable,
      disable,
      send,
    });
    hold.press();
    hold.press();
    expect(send.mock.calls).toEqual([[true]]);
    hold.release();
    await Promise.resolve();
    done();
    await hold.settled();
    expect(send.mock.calls).toEqual([[true], [false]]);
    expect(disable).toHaveBeenCalled();
  });
  it("preserves an already open mic and sends a single release", async () => {
    const disable = vi.fn(async () => {});
    const send = vi.fn();
    const hold = createTalkbackHold({
      isOn: () => true,
      enable: async () => {},
      disable,
      send,
    });
    hold.press();
    hold.release();
    hold.release();
    await hold.settled();
    expect(disable).not.toHaveBeenCalled();
    expect(send.mock.calls).toEqual([[true], [false]]);
  });
});

it("serializes rapid release/repress so an old restoration cannot turn off the new hold", async () => {
  let on = false;
  const operations: string[] = [];
  const hold = createTalkbackHold({
    isOn: () => on,
    enable: async () => {
      on = true;
      operations.push("on");
    },
    disable: async () => {
      on = false;
      operations.push("off");
    },
    send: () => {},
  });
  hold.press();
  hold.release();
  hold.press();
  await hold.settled();
  expect(on).toBe(true);
  hold.release();
  await hold.settled();
  expect(on).toBe(false);
  expect(operations).toEqual(["on", "off", "on", "off"]);
});
