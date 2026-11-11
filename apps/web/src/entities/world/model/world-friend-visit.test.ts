import { type ClientMessage } from "@loft/protocol";
import { afterEach, describe, expect, it, vi } from "vitest";
import { worldMessages as m } from "@/shared/api/mocks";
import { features } from "@/shared/config/features";
import { createWorld } from "./world";
function setup() {
  const sent: ClientMessage[] = [];
  const world = createWorld({ now: () => 0 });
  world.connected(message => sent.push(message));
  world.receive(m.snapshot({ selfUserId: "me", seq: 1, presences: [{ userId: "me" }] }));
  sent.length = 0;
  return { world, sent, state: () => world.store.getState() };
}
const friend = { userId: "friend", owner: "민트", name: "루프탑 작업실", floorNumber: 3 };
const original = features.friends;
afterEach(() => { Reflect.set(features, "friends", original); vi.restoreAllMocks(); });
describe("friend visits", () => {
  it("sends only friend id, asks for password, retries and closes even on same room success", () => {
    const { world, sent, state } = setup();
    expect(world.visitFriendStudio(friend)).toBe(true);
    expect(sent.at(-1)?.body).toMatchObject({ case: "visitFriendStudio", value: { friendUserId: "friend", password: "" } });
    expect(sent.at(-1)?.body.value).not.toHaveProperty("studioId");
    world.receive(m.error("STU-002"));
    expect(state().entry).toMatchObject({ askPassword: true, pending: false, visit: friend });
    world.visitFriendStudio(friend, "secret");
    world.receive(m.error("STU-003"));
    expect(state().entry).toMatchObject({ pending: false, error: "STU-003" });
    world.visitFriendStudio(friend, "correct");
    world.receive(m.studioEntered({ studio: { studioId: "new", name: "room" }, selfUserId: "me", seq: 1, presences: [{ userId: "me" }] }));
    expect(state().entry).toBeNull();
    world.visitFriendStudio(friend);
    world.receive(m.studioEntered({ studio: { studioId: "new", name: "room" }, selfUserId: "me", seq: 1, presences: [{ userId: "me" }] }));
    expect(state().entry).toBeNull();
    world.dispose();
  });
  it.each(["SOC-009", "SOC-010", "STU-005", "STU-006", "STU-024", "COM-503", "WLD-004"])("ends %s with a notice, keeping the current place", code => {
    const { world, state } = setup();
    const floor = state().floor;
    world.visitFriendStudio(friend); world.receive(m.error(code));
    expect(state().entry).toBeNull(); expect(state().notice?.code).toBe(code); expect(state().floor).toEqual(floor);
    world.dispose();
  });
  it("flag off sends nothing", () => {
    Reflect.set(features, "friends", false);
    const { world, sent } = setup();
    expect(world.visitFriendStudio(friend)).toBe(false); expect(sent).toEqual([]); world.dispose();
  });
});

it.each(['resume', 'enterStudio', 'friend'] as const)('reports whether %s StudioEntered answers a requested entry', path => {
  const { world, state } = setup();
  const listener = vi.fn();
  world.onStudioEntered(listener);
  if (path === 'enterStudio') expect(world.enterStudio('new')).toBe(true);
  if (path === 'friend') expect(world.visitFriendStudio(friend)).toBe(true);
  expect(state().entry !== null).toBe(path !== 'resume');
  world.receive(m.studioEntered({ studio: { studioId: 'new', name: 'room' }, selfUserId: 'me', seq: 1, presences: [{ userId: 'me' }] }));
  expect(listener).toHaveBeenCalledWith(path === 'friend', path !== 'resume');
  expect(state().entry).toBeNull();
  world.dispose();
});
