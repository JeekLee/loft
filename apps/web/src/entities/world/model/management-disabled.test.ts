import { expect, it, vi } from "vitest";
import { StudioExitReason } from "@loft/protocol";
import { worldMessages as m } from "@/shared/api/mocks";
import { createWorld } from "./world";
vi.mock("@/shared/config/features", () => ({ features: { studioManagement: false } }));
it("keeps KICKED exit handling unchanged and does not send kicks while flagged off", () => {
  const world = createWorld({ now: () => 0 });
  world.connected(() => {});
  world.receive(
    m.snapshot({
      studio: { studioId: "s", ownerUserId: "self" },
      selfUserId: "self",
      presences: [{ userId: "self" }, { userId: "guest" }],
    }),
  );
  expect(world.kickFromStudio("guest", 0)).toBe(false);
  world.receive(
    m.studioExited("s", { floorId: "2", selfUserId: "self", presences: [] }, StudioExitReason.KICKED),
  );
  expect(world.store.getState().notice?.code).toBe("studio-closed");
  world.dispose();
});
