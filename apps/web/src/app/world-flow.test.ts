import { EmoteKind } from "@loft/protocol";
import { setupServer } from "msw/node";
import { afterAll, afterEach, beforeAll, describe, expect, it, vi } from "vitest";

import { bindWorldSession, createWorld } from "@/entities/world";
import { worldWsHandler } from "@/shared/api/mocks";
import { createSocketClient } from "@/shared/api/realtime";

vi.mock("@/shared/lib/telemetry", () => ({ recordClientEvent: vi.fn() }));

/**
 * The real socket client and world store against the MSW mock world (binary protobuf frames through the
 * interceptor): the same path `pnpm dev` with `VITE_LOFT_MOCKS=true` uses.
 */
const server = setupServer();
beforeAll(() => server.listen({ onUnhandledRequest: "error" }));
afterEach(() => server.resetHandlers());
afterAll(() => server.close());

const self = { userId: "me", displayName: "루나", tag: "0427" };

function connect(options: Partial<Parameters<typeof worldWsHandler>[0]> = {}) {
  server.use(worldWsHandler({ self, tickMs: null, ...options }));
  const world = createWorld({ now: () => Date.now() });
  const client = createSocketClient({ url: "ws://localhost/ws", now: () => Date.now(), random: () => 0.5 });
  const unbind = bindWorldSession(world, client);
  client.connect();
  const state = () => world.store.getState();
  return {
    world,
    state,
    stop: () => {
      unbind();
      client.disconnect();
    },
  };
}

describe("world flow against the mock world", () => {
  it("joins, sees the floor's people, bubbles, emotes and rides the elevator", async () => {
    const { world, state, stop } = connect();

    await vi.waitFor(() => expect(state().status).toBe("joined"));
    expect(state().selfUserId).toBe("me");
    expect(Object.values(state().people).map((p) => p.name).sort()).toEqual(["가람", "다온", "루나", "솔"]);
    expect(state().seq).toBeGreaterThanOrEqual(1n);

    world.sendChat("안녕하세요");
    await vi.waitFor(() => expect(state().bubbles.me?.text).toBe("안녕하세요"));
    world.sendEmote(EmoteKind.MUSIC);
    await vi.waitFor(() => expect(state().emotes.me?.kind).toBe(EmoteKind.MUSIC));

    world.openElevator();
    // Floor 2: 하늘 in the hallway and 봄 in a studio (M4: a floor counts its rooms too).
    await vi.waitFor(() => expect(state().elevator.floors?.map((f) => f.online)).toEqual([4, 2]));
    world.rideElevator("2");
    await vi.waitFor(() => expect(state().floor?.floorId).toBe("2"));
    expect(state().elevator.open).toBe(false);
    expect(Object.values(state().people).map((p) => p.name).sort()).toEqual(["루나", "하늘"]);
    stop();
  });

  it("answers a third bubble within a second with the rate-limit error", async () => {
    const { world, state, stop } = connect();
    await vi.waitFor(() => expect(state().status).toBe("joined"));

    world.sendChat("하나");
    world.sendChat("둘");
    world.sendChat("셋");

    await vi.waitFor(() => expect(state().notice?.code).toBe("WLD-004"));
    stop();
  });

  it("is refused when the building is full", async () => {
    const { state, stop } = connect({ full: true });
    await vi.waitFor(() => expect(state().status).toBe("rejected"));
    expect(state().notice?.code).toBe("WLD-001");
    stop();
  });

  it("moves the bots (positions batches) without a gap", async () => {
    const { state, stop } = connect({ tickMs: 20, random: () => 0.01 });
    await vi.waitFor(() => expect(state().status).toBe("joined"));
    const start = state().positions["bot-sol"];

    await vi.waitFor(() => expect(state().positions["bot-sol"]).not.toEqual(start));
    expect(state().status).toBe("joined");
    stop();
  });
});
