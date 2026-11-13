// @vitest-environment jsdom
import { cleanup, render, screen, within } from "@testing-library/react";
import { afterEach, describe, expect, it, vi } from "vitest";
import { createWorld, WorldProvider } from "@/entities/world";
import { worldMessages as m } from "@/shared/api/mocks";
import { t } from "@/shared/lib/i18n";

import { PeoplePanel } from "./PeoplePanel";
import { blocksQueryKey } from "@/entities/block";
import { QueryClient,QueryClientProvider } from "@tanstack/react-query";

import { friendsQueryKey } from "@/entities/friend";

vi.mock("@/shared/lib/telemetry", () => ({ recordClientEvent: vi.fn() }));
// The production build: VITE_FEATURE_VOICE unset (ruling R17).
vi.mock("@/shared/config/features", () => ({ features: { studios: true, voice: false } }));

afterEach(cleanup);

describe("PeoplePanel with the voice flag off", () => {
  it("hides mic icons while keeping friend menus", () => {
    const fetchSpy = vi.spyOn(globalThis, "fetch");
    const world = createWorld({ now: () => 0 });
    world.connected(() => {});
    world.receive(
      m.snapshot({
        seq: 1,
        selfUserId: "u1",
        presences: [
          { userId: "u1", displayName: "루나", tag: "0427" },
          { userId: "u2", displayName: "솔", tag: "1111" },
        ],
      }),
    );
    const client = new QueryClient({ defaultOptions: { queries: { staleTime: Infinity } } });
    client.setQueryData(blocksQueryKey, []);
    client.setQueryData(friendsQueryKey, { friends: [], received: [], sent: [], acceptsRequests: true });
    render(
      <QueryClientProvider client={client}>
      <WorldProvider world={world}>
        <PeoplePanel />
      </WorldProvider></QueryClientProvider>,
    );
    const list = screen.getByRole("list", { name: t("world.people.listLabel") });
    expect(within(list).getAllByRole("listitem").map((li) => li.textContent)).toEqual([`루나${t("world.people.self")}`, "솔"]);
    expect(within(list).getAllByRole("button")).toHaveLength(3);
    expect(within(list).queryAllByRole("img")).toEqual([]);
    expect(screen.queryByRole("button", { name: t("world.people.menu.open", { name: "솔" }) })).not.toBeNull();
    expect(fetchSpy).not.toHaveBeenCalled();
  });
});
