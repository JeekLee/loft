import { create, ServerMessageSchema, StudioExitReason } from "@loft/protocol";
import { afterEach, expect, it, vi } from "vitest";
import { worldMessages as m } from "@/shared/api/mocks";
import { createWorld } from "./world";
vi.mock("@/shared/config/features", () => ({ features: { studioManagement: true } }));
afterEach(() => vi.restoreAllMocks());
function setup() {
  const send = vi.fn();
  const world = createWorld({ now: () => 1000 });
  world.connected(send);
  world.receive(
    m.snapshot({
      selfUserId: "self",
      studio: { studioId: "s", ownerUserId: "self" },
      presences: [{ userId: "self" }, { userId: "guest" }],
    }),
  );
  return { world, send };
}
it("sends a guarded realtime kick and consumes direct success", () => {
  const { world, send } = setup();
  expect(world.kickFromStudio("guest", 30)).toBe(true);
  expect(send.mock.lastCall?.[0].body).toMatchObject({
    case: "kickFromStudio",
    value: { userId: "guest", banMinutes: 30 },
  });
  expect(world.kickFromStudio("guest", 30)).toBe(false);
  world.receive(create(ServerMessageSchema, { body: { case: "kickResult", value: { userId: "guest" } } }));
  expect(world.store.getState().kick).toMatchObject({ status: "success", userId: "guest" });
  world.dispose();
});
it("handles kick errors and disallows self, invalid duration and non-owner", () => {
  const { world } = setup();
  expect(world.kickFromStudio("self", 0)).toBe(false);
  expect(world.kickFromStudio("guest", 1)).toBe(false);
  world.kickFromStudio("guest", 0);
  world.receive(m.error("STU-027"));
  expect(world.store.getState().kick).toMatchObject({ status: "error", code: "STU-027" });
  world.store.setState({ studio: { ...world.store.getState().studio!, ownerUserId: "other" } });
  expect(world.kickFromStudio("guest", 0)).toBe(false);
  world.dispose();
});
it("moves a kicked viewer to the door and preserves rounded remaining ban minutes", () => {
  const { world } = setup();
  const exited = m.studioExited(
    "s",
    { floorId: "2", selfUserId: "self", presences: [{ userId: "self" }] },
    StudioExitReason.KICKED,
  );
  if (exited.body.case === "studioExited") exited.body.value.banUntilMs = 61_001n;
  world.receive(exited);
  expect(world.store.getState().studio).toBeNull();
  expect(world.store.getState().notice).toMatchObject({ code: "studio-kicked", minutes: 2 });
  world.dispose();
});
it("banned entry is a centre notice using the server retry payload", () => {
  const { world } = setup();
  world.receive(
    create(ServerMessageSchema, {
      body: { case: "error", value: { code: "STU-024", retryAfterMinutes: 23 } },
    }),
  );
  expect(world.store.getState().notice).toMatchObject({ code: "STU-024", minutes: 23 });
  expect(world.store.getState().notice?.anchor).toBeUndefined();
  world.dispose();
});
it("uses the server clock sample for kick-ban minutes when the local clock is skewed", () => {
  const { world } = setup();
  world.receive(m.pong(1000, 3_601_000));
  const exited = m.studioExited(
    "s",
    { floorId: "2", selfUserId: "self", presences: [] },
    StudioExitReason.KICKED,
  );
  if (exited.body.case === "studioExited") exited.body.value.banUntilMs = 3_661_000n;
  world.receive(exited);
  expect(world.store.getState().notice).toMatchObject({ code: "studio-kicked", minutes: 1 });
  world.dispose();
});
it("does not mistake unrelated realtime feedback for a pending kick failure", () => {
  const { world } = setup(); world.kickFromStudio("guest", 0); world.receive(m.error("WLD-003"));
  expect(world.store.getState().kick.status).toBe("pending"); expect(world.store.getState().notice?.code).toBe("WLD-003"); world.dispose();
});
