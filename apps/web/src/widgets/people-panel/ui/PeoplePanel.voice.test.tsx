// @vitest-environment jsdom
import { QueryClient, QueryClientProvider } from "@tanstack/react-query";
import { act, cleanup, fireEvent, render, screen, waitFor, within } from "@testing-library/react";
import { setupServer } from "msw/node";
import { afterAll, afterEach, beforeAll, describe, expect, it, vi } from "vitest";
import { createStore } from "zustand/vanilla";

import { type Voice, VoiceProvider, type VoiceState } from "@/entities/voice";
import { createWorld, WorldProvider } from "@/entities/world";
import { closeReport, ReportDialogHost } from "@/features/report-user";
import { createModerationMock, type ModerationMockOptions, worldMessages as m } from "@/shared/api/mocks";
import { t } from "@/shared/lib/i18n";
import { clearToasts, toastStore } from "@/shared/ui/toast";

import { PeoplePanel } from "./PeoplePanel";

// Voice and moderation actions coexist with the friend menu.
vi.mock("@/shared/config/features", async importOriginal => {
  const original = await importOriginal<typeof import("@/shared/config/features")>();
  return { features: { ...original.features, } };
});
vi.mock("@/shared/lib/telemetry", () => ({ recordClientEvent: vi.fn() }));

const server = setupServer();
beforeAll(() => server.listen({ onUnhandledRequest: "error" }));
afterEach(() => {
  cleanup();
  closeReport();
  clearToasts();
  server.resetHandlers();
});
afterAll(() => server.close());

function fakeVoice(state: Partial<VoiceState>) {
  const store = createStore<VoiceState>()(() => ({
    status: "connected",
    mic: "off",
    inputDevices: [],
    selectedInputId: null,
    canPlaybackAudio: true,
    participants: {},
    muted: {},
    subscribed: [], audible: [],
    ...state,
  }));
  return {
    store,
    setMuted: vi.fn((identity: string, muted: boolean) => {
      const next: Record<string, true> = { ...store.getState().muted };
      if (muted) next[identity] = true;
      else delete next[identity];
      store.setState({ muted: next });
    }),
  };
}

function setup(options: ModerationMockOptions = {}, voiceState: Partial<VoiceState> = {}) {
  const moderation = createModerationMock({
    selfUserId: "u1",
    people: { u2: { name: "솔", tag: "1111" }, u3: { name: "가람", tag: "2222" } },
    ...options,
  });
  server.use(...moderation.handlers);
  const voice = fakeVoice(voiceState);
  const world = createWorld({ now: () => Date.UTC(2026, 10, 5) });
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
  render(
    <QueryClientProvider client={new QueryClient({ defaultOptions: { queries: { retry: false }, mutations: { retry: false } } })}>
      <WorldProvider world={world}>
        <VoiceProvider voice={voice as unknown as Voice}>
          <PeoplePanel />
          <ReportDialogHost />
        </VoiceProvider>
      </WorldProvider>
    </QueryClientProvider>,
  );
  return { voice, moderation, world };
}

const row = (name: string) => {
  const list = screen.getByRole("list", { name: t("world.people.listLabel") });
  const item = within(list)
    .getAllByRole("listitem")
    .find((li) => li.querySelector("[data-person-name]")?.textContent === name);
  if (!item) throw new Error(`no row ${name}`);
  return item;
};
const menuButton = (name: string) => within(row(name)).getByRole("button", { name: t("world.people.menu.open", { name }) });
const menu = () => screen.getByRole("menu");
const item = (key: "mute" | "unmute" | "block" | "unblock" | "report") =>
  within(menu()).getByRole("menuitem", { name: t(`world.people.menu.${key}`) });

describe("PeoplePanel with voice (M3 V7)", () => {
  it("shows each row's mic: off, on, speaking (no LiveKit presence = off)", () => {
    setup({}, { participants: { u2: { speaking: false, level: 0, micOn: true }, u3: { speaking: true, level: 0.5, micOn: true } } });
    expect(within(row("루나")).getByRole("img", { name: t("world.people.mic.off") })).toBeTruthy();
    expect(within(row("솔")).getByRole("img", { name: t("world.people.mic.on") })).toBeTruthy();
    expect(within(row("가람")).getByRole("img", { name: t("world.people.mic.speaking") })).toBeTruthy();
  });

  it("has a ⋯ menu on others' rows, not on mine", () => {
    setup();
    expect(within(row("루나")).queryByRole("button", { name: t("world.people.menu.open", { name: "루나" }) })).toBeNull();
    expect(menuButton("솔").getAttribute("aria-haspopup")).toBe("menu");
    expect(menuButton("솔").getAttribute("aria-expanded")).toBe("false");
  });

  it("the menu works by keyboard: opens on the first item, arrows move, Escape closes back to the button", () => {
    setup();
    const trigger = menuButton("솔");
    trigger.focus();
    fireEvent.keyDown(trigger, { key: "ArrowDown" });
    expect(trigger.getAttribute("aria-expanded")).toBe("true");
    expect(within(menu()).getAllByRole("menuitem").map((i) => i.textContent)).toEqual([
      t("friends.person.request"),
      t("world.people.menu.mute"),
      t("world.people.menu.block"),
      t("world.people.menu.report"),
    ]);
    expect(document.activeElement).toBe(within(menu()).getByRole("menuitem", { name: t("friends.person.request") }));
    fireEvent.keyDown(document.activeElement!, { key: "ArrowDown" });
    expect(document.activeElement).toBe(item("mute"));
    fireEvent.keyDown(document.activeElement!, { key: "ArrowDown" });
    expect(document.activeElement).toBe(item("block"));
    fireEvent.keyDown(document.activeElement!, { key: "End" });
    expect(document.activeElement).toBe(item("report"));
    fireEvent.keyDown(document.activeElement!, { key: "ArrowDown" });
    expect(document.activeElement).toBe(within(menu()).getByRole("menuitem", { name: t("friends.person.request") }));
    fireEvent.keyDown(document.activeElement!, { key: "ArrowUp" });
    expect(document.activeElement).toBe(item("report"));
    fireEvent.keyDown(document.activeElement!, { key: "Escape" });
    expect(screen.queryByRole("menu")).toBeNull();
    expect(document.activeElement).toBe(trigger);
  });

  it("opens upward when there is no room below in the list (review V7 M4)", () => {
    setup();
    // jsdom has no Tailwind CSS: give the list its `overflow-y-auto` inline.
    screen.getByRole("tabpanel").style.overflowY = "auto";
    const rect = (top: number, height: number) => ({ top, bottom: top + height, height, left: 0, right: 100, width: 100, x: 0, y: top, toJSON: () => ({}) }) as DOMRect;
    vi.spyOn(Element.prototype, "getBoundingClientRect").mockImplementation(function (this: Element) {
      if (this.getAttribute("role") === "tabpanel") return rect(0, 300);
      if (this.getAttribute("role") === "menu") return rect(280, 130);
      if (this.getAttribute("aria-haspopup") === "menu") return rect(240, 40);
      return rect(0, 0);
    });
    fireEvent.click(menuButton("솔"));
    expect(menu().className).toContain("bottom-full");
    vi.restoreAllMocks();
  });

  it("opens downward when it fits", () => {
    setup();
    fireEvent.click(menuButton("솔"));
    expect(menu().className).toContain("top-full");
  });

  it("closes on a click outside", () => {
    setup();
    fireEvent.click(menuButton("솔"));
    expect(menu()).toBeTruthy();
    fireEvent.pointerDown(document.body);
    expect(screen.queryByRole("menu")).toBeNull();
  });

  it("음소거 is local and toggles to 음소거 해제", () => {
    const { voice, moderation } = setup();
    fireEvent.click(menuButton("솔"));
    fireEvent.click(item("mute"));
    expect(voice.setMuted).toHaveBeenLastCalledWith("u2", true);
    expect(screen.queryByRole("menu")).toBeNull();
    fireEvent.click(menuButton("솔"));
    fireEvent.click(item("unmute"));
    expect(voice.setMuted).toHaveBeenLastCalledWith("u2", false);
    expect(moderation.calls.filter((c) => !c.startsWith("GET"))).toEqual([]);
  });

  it("차단 keeps the person listed with 차단됨; 차단 해제 removes the badge", async () => {
    const { moderation } = setup();
    await waitFor(() => expect(moderation.calls).toContain("GET /api/me/blocks"));
    fireEvent.click(menuButton("솔"));
    await act(async () => fireEvent.click(item("block")));
    await waitFor(() => expect(within(row("솔")).getByText(t("world.people.blocked"))).toBeTruthy());
    expect(moderation.calls).toContain("PUT /api/me/blocks/u2");
    fireEvent.click(menuButton("솔"));
    await act(async () => fireEvent.click(item("unblock")));
    await waitFor(() => expect(within(row("솔")).queryByText(t("world.people.blocked"))).toBeNull());
    expect(moderation.calls).toContain("DELETE /api/me/blocks/u2");
  });

  it("shows someone already blocked as 차단됨 from the list", async () => {
    setup({ blocks: [{ userId: "u3", name: "가람", tag: "2222", blockedAt: "2026-11-01T00:00:00Z" }] });
    expect(await within(row("가람")).findByText(t("world.people.blocked"))).toBeTruthy();
    expect(within(row("솔")).queryByText(t("world.people.blocked"))).toBeNull();
  });

  it("a rate-limited block says 잠시 후 다시 시도해 주세요", async () => {
    setup({ failures: { block: [{ status: 429, code: "COM-429", retryAfterSeconds: 30 }] } });
    fireEvent.click(menuButton("솔"));
    await act(async () => fireEvent.click(item("block")));
    await waitFor(() =>
      expect(toastStore.getState().toasts.map((x) => x.message)).toEqual([t("moderation.error.tooMany")]),
    );
    expect(within(row("솔")).queryByText(t("world.people.blocked"))).toBeNull();
  });

  it("신고 opens the report dialog for that person", () => {
    setup();
    fireEvent.click(menuButton("솔"));
    fireEvent.click(item("report"));
    expect(screen.getByRole("dialog", { name: t("report.title", { name: "솔" }) })).toBeTruthy();
  });

  it("marks a person I muted on their row (R22), and the mark goes on 음소거 해제", () => {
    setup();
    const marker = () => within(row("솔")).queryByRole("img", { name: t("world.people.muted") });
    expect(marker()).toBeNull();
    fireEvent.click(menuButton("솔"));
    fireEvent.click(item("mute"));
    expect(marker()).toBeTruthy();
    expect(within(row("가람")).queryByRole("img", { name: t("world.people.muted") })).toBeNull();
    fireEvent.click(menuButton("솔"));
    fireEvent.click(item("unmute"));
    expect(marker()).toBeNull();
  });

  it("a muted person from an earlier visit is marked from the start", () => {
    setup({}, { muted: { u3: true } });
    expect(within(row("가람")).getByRole("img", { name: t("world.people.muted") })).toBeTruthy();
  });

  it("the report survives the person leaving the floor, and still goes out (review V7 I2)", async () => {
    const { world, moderation } = setup();
    fireEvent.click(menuButton("솔"));
    fireEvent.click(item("report"));
    const dialog = () => screen.queryByRole("dialog", { name: t("report.title", { name: "솔" }) });
    fireEvent.click(within(dialog()!).getByRole("radio", { name: t("report.reasons.OTHER") }));
    fireEvent.change(within(dialog()!).getByRole("textbox"), { target: { value: "계속 따라와요" } });
    act(() => world.receive(m.left({ seq: 2 }, "u2")));
    expect(screen.queryByRole("list", { name: t("world.people.listLabel") })?.textContent).not.toContain("솔");
    expect(dialog()).toBeTruthy();
    expect((within(dialog()!).getByRole("textbox") as HTMLTextAreaElement).value).toBe("계속 따라와요");
    await act(async () => fireEvent.click(within(dialog()!).getByRole("button", { name: t("report.submit") })));
    await waitFor(() => expect(dialog()).toBeNull());
    expect(moderation.reports).toEqual([{ targetUserId: "u2", reason: "OTHER", detail: "계속 따라와요" }]);
  });
});
