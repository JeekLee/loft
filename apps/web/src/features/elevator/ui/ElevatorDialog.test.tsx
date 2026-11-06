// @vitest-environment jsdom
import { type ClientMessage, StudioSlotState } from "@loft/protocol";
import { act, cleanup, fireEvent, render, screen, within } from "@testing-library/react";
import { afterEach, describe, expect, it, vi } from "vitest";

import { createWorld, WorldProvider } from "@/entities/world";
import { worldMessages as m } from "@/shared/api/mocks";
import { t } from "@/shared/lib/i18n";

import { ElevatorDialog } from "./ElevatorDialog";

vi.mock("@/shared/lib/telemetry", () => ({ recordClientEvent: vi.fn() }));
// Rule 11: the studios flag per test (build-time `features`; on in Vitest via .env.test).
const flags = vi.hoisted(() => ({ studios: true }));
vi.mock("@/shared/config/features", () => ({ features: flags }));

afterEach(() => {
  cleanup();
  flags.studios = true;
});

const MAP = "map";

function setup() {
  const sent: ClientMessage[] = [];
  const world = createWorld({ now: () => 0 });
  world.connected((message) => sent.push(message));
  world.receive(m.snapshot({ seq: 1, selfUserId: "u1", presences: [{ userId: "u1" }] }));
  render(
    <WorldProvider world={world}>
      <button type="button">{MAP}</button>
      <ElevatorDialog />
    </WorldProvider>,
  );
  return { world, sent, last: () => sent.at(-1) };
}

const floors = () => m.floorList([
  { floorId: "1", number: 1, online: 3 },
  { floorId: "2", number: 2, online: 0 },
]);

describe("ElevatorDialog", () => {
  it("is closed until the map opens it, then asks for the floor list", () => {
    const { world, last } = setup();
    expect(screen.queryByRole("dialog")).toBeNull();

    act(() => world.openElevator());

    expect(screen.getByRole("dialog", { name: t("world.elevator.title") })).toBeTruthy();
    expect(last()?.body.case).toBe("listFloors");
    expect(screen.getByText(t("world.elevator.loading"))).toBeTruthy();
  });

  it("lists floors with number, online count and the 4 slots (비어있음), marks the current floor", () => {
    const { world } = setup();
    act(() => world.openElevator());
    act(() => world.receive(floors()));

    const current = screen.getByRole("button", { name: new RegExp(t("world.elevator.go", { number: 1 })) });
    expect(current.hasAttribute("disabled")).toBe(true);
    expect(within(current).getByText(t("world.elevator.current"))).toBeTruthy();
    expect(within(current).getByText(t("world.elevator.online", { count: 3 }))).toBeTruthy();

    const second = screen.getByRole("button", { name: new RegExp(t("world.elevator.go", { number: 2 })) });
    expect(within(second).getAllByText(t("world.elevator.emptySlot"))).toHaveLength(4);
  });

  it("rides to the chosen floor and closes when the floor changed", () => {
    const { world, last } = setup();
    act(() => world.openElevator());
    act(() => world.receive(floors()));

    fireEvent.click(screen.getByRole("button", { name: new RegExp(t("world.elevator.go", { number: 2 })) }));
    expect(last()?.body).toEqual(expect.objectContaining({ case: "useElevator", value: expect.objectContaining({ floorId: "2" }) }));
    expect(screen.getByText(t("world.elevator.moving"))).toBeTruthy();

    act(() => world.receive(m.floorChanged("1", { floorId: "2", seq: 9, selfUserId: "u1", presences: [{ userId: "u1" }] })));
    expect(screen.queryByRole("dialog")).toBeNull();
  });

  it("closes with Escape and gives the focus back", () => {
    const { world } = setup();
    const map = screen.getByRole("button", { name: MAP });
    map.focus();
    act(() => world.openElevator());
    expect(document.activeElement).not.toBe(map);

    fireEvent.keyDown(document.activeElement!, { key: "Escape" });

    expect(screen.queryByRole("dialog")).toBeNull();
    expect(world.store.getState().elevator.open).toBe(false);
    expect(document.activeElement).toBe(map);
  });

  it("keeps the focus in the dialog while a ride is pending, so Escape still closes it after an error (I1)", () => {
    const { world } = setup();
    const map = screen.getByRole("button", { name: MAP });
    map.focus();
    act(() => world.openElevator());
    act(() => world.receive(floors()));
    const second = screen.getByRole("button", { name: new RegExp(t("world.elevator.go", { number: 2 })) });
    second.focus();

    fireEvent.click(second);
    expect(second.getAttribute("aria-disabled")).toBe("true");
    expect(second.hasAttribute("disabled")).toBe(false);
    expect(document.activeElement).toBe(second);
    fireEvent.click(second); // no second ride while pending
    act(() => world.receive(m.error("WLD-008")));

    // Escape works even if the focus ended up on <body>.
    document.body.focus();
    fireEvent.keyDown(document.body, { key: "Escape" });
    expect(screen.queryByRole("dialog")).toBeNull();
    expect(document.activeElement).toBe(map);
  });

  it("stays pending when an unrelated notice is dismissed (M2)", () => {
    const { world, sent } = setup();
    act(() => world.receive(m.error("WLD-004")));
    const noticeId = world.store.getState().notice!.id;
    act(() => world.openElevator());
    act(() => world.receive(floors()));
    fireEvent.click(screen.getByRole("button", { name: new RegExp(t("world.elevator.go", { number: 2 })) }));

    act(() => world.dismissNotice(noticeId));

    expect(screen.getByText(t("world.elevator.moving"))).toBeTruthy();
    expect(sent.filter((s) => s.body.case === "useElevator")).toHaveLength(1);
  });

  it("re-enables the floors after an error reply", () => {
    const { world } = setup();
    act(() => world.openElevator());
    act(() => world.receive(floors()));
    const second = screen.getByRole("button", { name: new RegExp(t("world.elevator.go", { number: 2 })) });
    fireEvent.click(second);
    expect(second.getAttribute("aria-disabled")).toBe("true");

    act(() => world.receive(m.error("WLD-008")));

    expect(second.getAttribute("aria-disabled")).toBe("false");
  });

  describe("studios on (VITE_FEATURE_STUDIOS, M4)", () => {
    const studioFloors = () =>
      m.floorList([
        { floorId: "1", number: 1, online: 3 },
        {
          floorId: "2",
          number: 2,
          online: 5,
          slots: [
            { slot: 1, state: StudioSlotState.OCCUPIED, name: "솔의 방", studioId: "s1", online: 2 },
            { slot: 3, state: StudioSlotState.LOCKED, name: "비밀 작업실", studioId: "s3", online: 0 },
          ],
        },
      ]);

    it("shows each door's name, lock and head count; empty slots stay 비어있음", () => {
      const { world } = setup();
      act(() => world.openElevator());
      act(() => world.receive(studioFloors()));
      const second = screen.getByRole("button", { name: new RegExp(t("world.elevator.go", { number: 2 })) });
      expect(within(second).getByText("솔의 방")).toBeTruthy();
      expect(within(second).getByText(t("world.elevator.slotOnline", { count: 2 }))).toBeTruthy();
      expect(within(second).getByText(t("world.elevator.slotLocked"))).toBeTruthy();
      expect(within(second).getAllByText(t("world.elevator.emptySlot"))).toHaveLength(2);
    });

    it("asks for the list again on FloorsChanged while open", () => {
      const { world, sent } = setup();
      act(() => world.openElevator());
      act(() => world.receive(m.floorsChanged()));
      expect(sent.filter((s) => s.body.case === "listFloors")).toHaveLength(2);
    });

    it("flag off: names only, no lock or head count (M2 look)", () => {
      flags.studios = false;
      const { world } = setup();
      act(() => world.openElevator());
      act(() => world.receive(studioFloors()));
      const second = screen.getByRole("button", { name: new RegExp(t("world.elevator.go", { number: 2 })) });
      expect(within(second).getByText("솔의 방")).toBeTruthy();
      expect(within(second).queryByText(t("world.elevator.slotLocked"))).toBeNull();
      expect(within(second).queryByText(t("world.elevator.slotOnline", { count: 2 }))).toBeNull();
    });
  });
});
