import { create, ServerMessageSchema } from "@loft/protocol";
import { afterEach, expect, it, vi } from "vitest";

import { worldMessages as m } from "@/shared/api/mocks";
import { features } from "@/shared/config/features";
import { clearToasts, toastStore } from "@/shared/ui/toast";

import { createWorld } from "./world";

const studio = { studioId: "room", floorId: "2", name: "Room" };
const redesign = (design = "live") => {
  const snapshot = m.snapshot({ studio, seq: 99, selfUserId: "me", presences: [{ userId: "me", x: 64, y: 96 }] });
  if (snapshot.body.case !== "snapshot") throw new Error("snapshot");
  snapshot.body.value.floor!.mapId = "studio-live";
  snapshot.body.value.studio!.design = design;
  return create(ServerMessageSchema, { scope: snapshot.scope, body: { case: "studioRedesigned", value: { snapshot: snapshot.body.value } } });
};
afterEach(() => { clearToasts(); Object.assign(features, { studioDesigns: true }); vi.restoreAllMocks(); });
const setup = () => {
  const world = createWorld({ now: () => 1000 });
  const send = vi.fn();
  world.connected(send);
  world.receive(m.studioEntered({ studio, seq: 3, selfUserId: "me", presences: [{ userId: "me", x: 208, y: 112, seatId: "old-seat" }, { userId: "old" }] }));
  send.mockClear();
  return { world, send };
};
it("replaces the room baseline and input without entering or sending subscriptions", () => {
  const { world, send } = setup();
  const entered = vi.fn();
  world.onStudioEntered(entered);
  world.sendMove({ x: 210, y: 112, facing: 1, moving: true });
  send.mockClear();
  world.receive(redesign());
  const state = world.store.getState();
  expect(state.floor?.mapId).toBe("studio-live");
  expect(state.seq).toBe(99n);
  expect(Object.keys(state.people)).toEqual(["me"]);
  expect(state.people.me?.seatId).toBe("");
  expect(state.positions.me).toMatchObject({ x: 64, y: 96, moving: false });
  expect(state.input.barrier).toBe(state.input.lastSent);
  expect(entered).not.toHaveBeenCalled();
  expect(send).not.toHaveBeenCalled();
  expect(toastStore.getState().toasts.at(-1)?.message).toBe("작업실 디자인이 라이브 룸으로 바뀌었어요");
  world.receive(m.joined({ seq: 98, studioId: studio.studioId }, { userId: "covered", displayName: "이전 사람" }));
  expect(world.store.getState().people.covered).toBeUndefined();
  expect(world.store.getState().seq).toBe(99n);
  world.receive(m.joined({ seq: 100, studioId: studio.studioId }, { userId: "new", displayName: "새 사람" }));
  expect(world.store.getState().people.new?.name).toBe("새 사람");
  expect(world.store.getState().seq).toBe(100n);
  expect(send).not.toHaveBeenCalled();
  world.dispose();
});
it("ignores redesigns when disabled or outside the current studio", () => {
  const { world } = setup();
  const before = world.store.getState();
  const message = redesign();
  message.scope!.studioId = "elsewhere";
  world.receive(message);
  expect(world.store.getState()).toBe(before);
  Object.assign(features, { studioDesigns: false });
  world.receive(redesign());
  expect(world.store.getState()).toBe(before);
  world.dispose();
});

it("suppresses an expected own change for ten seconds, then expires", () => {
  let now = 1000;
  const world = createWorld({ now: () => now });
  world.connected(() => {});
  world.receive(m.studioEntered({ studio, selfUserId: "me", presences: [{ userId: "me" }] }));
  world.expectOwnRedesign(studio.studioId);
  world.receive(redesign());
  expect(toastStore.getState().toasts).toHaveLength(0);
  world.receive(redesign());
  expect(toastStore.getState().toasts).toHaveLength(1);
  clearToasts();
  world.expectOwnRedesign(studio.studioId);
  now += 10_001;
  world.receive(redesign());
  expect(toastStore.getState().toasts).toHaveLength(1);
  world.dispose();
});

it.each([
  ["default", "작업실 디자인이 기본으로 바뀌었어요"],
  ["listening", "작업실 디자인이 리스닝 룸으로 바뀌었어요"],
  ["recording", "작업실 디자인이 녹음 스튜디오로 바뀌었어요"],
  ["vinyl", "작업실 디자인이 바이닐 바로 바뀌었어요"],
  ["live", "작업실 디자인이 라이브 룸으로 바뀌었어요"],
])("uses the approved full sentence for %s", (design, sentence) => {
  const { world } = setup();
  world.receive(redesign(design));
  expect(toastStore.getState().toasts.at(-1)?.message).toBe(sentence);
  world.dispose();
});
