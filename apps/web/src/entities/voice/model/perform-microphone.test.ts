import { expect, it, vi } from "vitest";
import { createStore } from "zustand/vanilla";
import { suspendPerformMicrophone } from "./perform-microphone";

it.each([false, true])("restores microphone baseline %s, including a stop while reconnecting", async (enabled) => {
  const store = createStore(() => ({ status: "connected", mic: enabled ? "on" : "off" }));
  const set = vi.fn(async (enabled: boolean) => { void enabled; });
  const scope = suspendPerformMicrophone({ store, set, owner: () => "me" });
  await scope.ready; expect(set).toHaveBeenCalledWith(false);
  store.setState({ status: "reconnecting" }); const restoration = scope.restore();
  expect(set).toHaveBeenCalledTimes(1);
  store.setState({ status: "connected" }); await restoration;
  expect(set.mock.calls.map(([on]) => on)).toEqual(enabled ? [false, true] : [false]);
  scope.restore(); expect(set).toHaveBeenCalledTimes(enabled ? 2 : 1);
});
it("does not restore into a different world session", async () => {
  let owner: string | null = "me";
  const store = createStore(() => ({ status: "connected", mic: "on" }));
  const set = vi.fn(async (enabled: boolean) => { void enabled; });
  const scope = suspendPerformMicrophone({ store, set, owner: () => owner });
  await scope.ready; store.setState({ status: "reconnecting" }); const restoration = scope.restore(); owner = null;
  store.setState({ status: "off" }); owner = "other"; store.setState({ status: "connected" }); await restoration;
  expect(set.mock.calls.map(([on]) => on)).toEqual([false]);
});

it("waits for a stable connection when suspension completes after stop and reconnect", async () => {
  let resolve!: () => void;
  const gate = new Promise<void>((r) => { resolve = r; });
  const store = createStore(() => ({ status: "connected", mic: "on" }));
  const set = vi.fn((enabled: boolean) => enabled ? Promise.resolve() : gate);
  const scope = suspendPerformMicrophone({ store, set, owner: () => "me" });
  scope.restore(); store.setState({ status: "reconnecting" }); resolve(); await scope.ready; await Promise.resolve();
  expect(set.mock.calls.map(([enabled]) => enabled)).toEqual([false]);
  store.setState({ status: "connected" }); await Promise.resolve();
  expect(set.mock.calls.map(([enabled]) => enabled)).toEqual([false, true]);
});

it("awaits baseline restoration and exposes its failure with retry", async () => {
  const store = createStore(() => ({ status: "connected", mic: "on" }));
  let reject!: (error: Error) => void;
  const set = vi.fn((enabled: boolean) => enabled ? new Promise<void>((_resolve, fail) => { reject = fail; }) : Promise.resolve());
  const scope = suspendPerformMicrophone({ store, set, owner: () => "me" }); await scope.ready;
  let done = false; const restore = Promise.resolve(scope.restore()).then(() => { done = true; });
  await Promise.resolve(); await Promise.resolve(); expect(done).toBe(false);
  reject(new Error("restore failed")); await expect(restore).rejects.toThrow("restore failed");
  set.mockResolvedValue(undefined); await scope.restore();
  expect(set.mock.calls.map(([enabled]) => enabled)).toEqual([false, true, true]);
});
