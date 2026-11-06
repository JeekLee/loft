// @vitest-environment jsdom
import { Facing, create, ServerMessageSchema } from "@loft/protocol";
import { QueryClient, QueryClientProvider } from "@tanstack/react-query";
import { act, cleanup, fireEvent, render, screen, within } from "@testing-library/react";
import { Profiler } from "react";
import { afterEach, describe, expect, it, vi } from "vitest";

import { blocksQueryKey } from "@/entities/block";
import { createWorld, WorldProvider } from "@/entities/world";
import { worldMessages as m } from "@/shared/api/mocks";
import { t } from "@/shared/lib/i18n";

import { PeoplePanel } from "./PeoplePanel";

vi.mock("@/shared/lib/telemetry", () => ({ recordClientEvent: vi.fn() }));

afterEach(() => { cleanup(); vi.restoreAllMocks(); });

function setup() {
  const world = createWorld({ now: () => 0 });
  world.connected(() => {});
  world.receive(
    m.snapshot({
      seq: 1,
      selfUserId: "u1",
      presences: [
        { userId: "u1", displayName: "루나", tag: "0427" },
        { userId: "u2", displayName: "솔", tag: "1111" },
        { userId: "u3", displayName: "가람", tag: "2222" },
      ],
    }),
  );
  let renders = 0;
  // Voice is on in tests (.env.test): the rows read the block list (empty here, never fetched).
  const queryClient = new QueryClient({ defaultOptions: { queries: { staleTime: Infinity } } });
  queryClient.setQueryData(blocksQueryKey, []);
  render(
    <QueryClientProvider client={queryClient}>
      <WorldProvider world={world}>
        <Profiler id="people" onRender={() => (renders += 1)}>
          <PeoplePanel />
        </Profiler>
      </WorldProvider>
    </QueryClientProvider>,
  );
  return { world, renders: () => renders };
}

/** The name button (not the `⋯` menu button, whose name also starts with the name). */
const person = (name: string) =>
  screen.getByRole("button", { name: new RegExp(`^${name}(#\\d{4})?(${t("world.people.self")})?$`) });

describe("PeoplePanel", () => {
  it("hides only my away badge while visible and joined, without changing server presence", () => {
    const visibility = vi.spyOn(document, "visibilityState", "get").mockReturnValue("hidden");
    const { world } = setup();
    act(() => world.receive(create(ServerMessageSchema, {
      seq: 2n, scope: { worldId: "loft", floorId: "1" },
      body: { case: "presenceUpdated", value: { userId: "u1", displayName: "루나", tag: "0427", away: true } },
    })));
    expect(screen.getByText(t("world.people.away"))).toBeTruthy();
    visibility.mockReturnValue("visible");
    act(() => window.dispatchEvent(new Event("focus")));
    expect(screen.queryByText(t("world.people.away"))).toBeNull();
    expect(world.store.getState().people.u1?.away).toBe(true);
    act(() => world.disconnected());
    expect(screen.getByText(t("world.people.away"))).toBeTruthy();
    act(() => world.connected(() => {}));
    expect(screen.queryByText(t("world.people.away"))).toBeNull();
  });

  it("marks away people with readable text and restores the normal name on return", () => {
    const { world } = setup();
    const update = (away: boolean, seq: bigint) => create(ServerMessageSchema, {
      seq, scope: { worldId: "loft", floorId: "1" },
      body: { case: "presenceUpdated", value: { userId: "u2", displayName: "솔", tag: "1111", away } },
    });
    act(() => world.receive(update(true, 2n)));
    const row = screen.getByRole("button", { name: /솔.*자리 비움/ });
    expect(within(row).getByText(t("world.people.away"))).toBeTruthy();
    expect(within(row).getByText("솔").className).toContain("text-text");
    expect(within(row).getByText("솔").className).not.toContain("text-text-muted");
    expect(within(row).getByText("솔").className).toContain("font-sans");
    expect(world.store.getState().people.u2?.away).toBe(true);
    act(() => world.receive(update(false, 3n)));
    expect(screen.queryByText(t("world.people.away"))).toBeNull();
    expect(person("솔")).toBeTruthy();
  });

  it("has only the 사람 tab outside a studio, with the floor's head count", () => {
    setup();
    const tabs = screen.getAllByRole("tab");
    expect(tabs).toHaveLength(1);
    expect(tabs[0]?.textContent).toContain(t("world.people.tab"));
    expect(tabs[0]?.textContent).toContain(t("world.people.count", { count: 3 }));
    expect(screen.getByRole("tabpanel")).toBeTruthy();
  });

  it("lists names only — me first, then by name — without tags", () => {
    setup();
    const list = screen.getByRole("list", { name: t("world.people.listLabel") });
    const items = within(list).getAllByRole("listitem").map((li) => li.textContent);
    expect(items).toEqual([`루나${t("world.people.self")}`, "가람", "솔"]);
    expect(screen.queryByText("#1111")).toBeNull();
  });

  it("reveals the tag on hover, on keyboard focus, and on tap (no hover-only info)", () => {
    setup();
    const sol = person("솔");

    fireEvent.pointerEnter(sol);
    expect(within(sol).getByText("#1111")).toBeTruthy();
    fireEvent.pointerLeave(sol);
    expect(within(sol).queryByText("#1111")).toBeNull();

    fireEvent.focus(sol);
    expect(within(sol).getByText("#1111")).toBeTruthy();
    fireEvent.blur(sol);
    expect(within(sol).queryByText("#1111")).toBeNull();

    fireEvent.click(sol);
    expect(sol.getAttribute("aria-pressed")).toBe("true");
    expect(within(sol).getByText("#1111")).toBeTruthy();
    fireEvent.click(sol);
    expect(within(sol).queryByText("#1111")).toBeNull();
  });

  it("follows joins, leaves and renames", () => {
    const { world } = setup();
    act(() => world.receive(m.joined({ seq: 2 }, { userId: "u4", displayName: "다온", tag: "3333" })));
    expect(person("다온")).toBeTruthy();
    act(() => world.receive(m.left({ seq: 3 }, "u2")));
    expect(screen.queryByRole("button", { name: /^솔$/ })).toBeNull();
    act(() => world.receive(m.updated({ seq: 4 }, "u3", "가람이", "2222")));
    expect(person("가람이")).toBeTruthy();
  });

  it("does not re-render on position batches (20 Hz movement)", () => {
    const { world, renders } = setup();
    const before = renders();

    act(() => {
      for (let seq = 2; seq < 22; seq += 1) {
        world.receive(m.positions({ seq }, [{ userId: "u2", x: seq, y: seq, facing: Facing.RIGHT, moving: true }]));
      }
    });

    expect(world.store.getState().positions.u2?.x).toBe(21);
    expect(renders()).toBe(before);
  });

  it("inside a studio lists the studio's people (M4: the room snapshot replaces the floor)", () => {
    const { world } = setup();
    act(() =>
      world.receive(
        m.studioEntered({
          studio: { studioId: "public-1", name: "공개 작업실 1", floorId: "1", slot: 1 },
          seq: 1,
          selfUserId: "u1",
          presences: [
            { userId: "u1", displayName: "루나", tag: "0427" },
            { userId: "u9", displayName: "하늘", tag: "4444" },
          ],
        }),
      ),
    );
    const list = screen.getByRole("list", { name: t("world.people.listLabelStudio") });
    expect(within(list).getAllByRole("listitem").map((li) => li.textContent?.replace(t("world.people.self"), ""))).toEqual([
      "루나",
      "하늘",
    ]);
  });
});
