// @vitest-environment jsdom
import { QueryClient, QueryClientProvider } from "@tanstack/react-query";
import { act, cleanup, fireEvent, render, screen, waitFor, within } from "@testing-library/react";
import { create, ServerMessageSchema, StudioKind } from "@loft/protocol";
import { http, HttpResponse } from "msw";
import { setupServer } from "msw/node";
import { afterAll, afterEach, beforeAll, expect, it, vi } from "vitest";
import { createWorld, WorldProvider } from "@/entities/world";
import { activeWindowStore, openComputer } from "@/features/game-shell";
import { StudioComputer } from "@/widgets/studio-computer";
import { createStudioMock, createPlaybackMock, worldMessages as m } from "@/shared/api/mocks";
import { t } from "@/shared/lib/i18n";
import palette from "../../../../public/assets/art/palette.json";
vi.mock("@/shared/config/features", () => ({
  features: { studios: true, studioManagement: true, playback: true, studioDesigns: false },
}));
const server = setupServer();
beforeAll(() => server.listen({ onUnhandledRequest: "error" }));
afterEach(() => {
  cleanup();
  vi.unstubAllGlobals();
  server.resetHandlers();
  activeWindowStore.setState({ active: null });
});
afterAll(() => server.close());
function setup({ regulars = 0, guests = true } = {}) {
  const mock = createStudioMock({
    self: { userId: "self", name: "루나", tag: "1234" },
    studio: { name: "달빛", floor: 2, slot: 1 },
    members: [{ userId: "guest", name: "솔", tag: "1111" }],
    regulars: Array.from({ length: regulars }, (_, n) => ({
      userId: `regular-${n}`,
      name: `단골${n}`,
      tag: "2222",
      addedAt: "2026-11-06T00:00:00Z",
    })),
  });
  server.use(
    ...mock.handlers,
    ...createPlaybackMock({ isOwner: () => true }).handlers,
    http.get("*/assets/art/palette.json", () => HttpResponse.json(palette)),
  );
  const send = vi.fn();
  const world = createWorld({ now: () => 0 });
  world.connected(send);
  world.receive(
    m.snapshot({
      selfUserId: "self",
      presences: [
        { userId: "self" },
        ...(guests ? [{ userId: "guest", displayName: "솔", tag: "1111" }] : []),
      ],
      studio: {
        studioId: "studio-1",
        name: "달빛",
        ownerUserId: "self",
        kind: StudioKind.ALLOCATED,
        floorId: "2",
        slot: 1,
      },
    }),
  );
  const client = new QueryClient({
    defaultOptions: { queries: { retry: false }, mutations: { retry: false } },
  });
  openComputer();
  render(
    <QueryClientProvider client={client}>
      <WorldProvider world={world}>
        <StudioComputer />
      </WorldProvider>
    </QueryClientProvider>,
  );
  return { world, send, mock, client };
}
async function tab(name: string) {
  fireEvent.click(screen.getByRole("tab", { name }));
}
it("has all five tabs and saves plate and code-point-counted intro", async () => {
  const { mock } = setup();
  expect(screen.getAllByRole("tab")).toHaveLength(5);
  expect(screen.queryByRole("tab", { name: t("management.tabs.announcements") })).toBeNull();
  await tab(t("management.tabs.door"));
  fireEvent.click(await screen.findByRole("radio", { name: /하늘/u }));
  fireEvent.click(screen.getByRole("button", { name: t("management.plate.save") }));
  await waitFor(() => expect(mock.calls).toContain("door plate SKY"));
  const intro = screen.getByLabelText(t("management.intro.label"));
  fireEvent.change(intro, { target: { value: "😀".repeat(80) } });
  expect(screen.getByText("80 / 80")).toBeTruthy();
  fireEvent.change(intro, { target: { value: "😀".repeat(81) } });
  expect((intro as HTMLInputElement).value).toBe("😀".repeat(80));
  fireEvent.click(screen.getByRole("button", { name: t("management.intro.save") }));
  await waitFor(() => expect(mock.calls).toContain("door intro"));
});
it("regulars support exact nickname, duplicate, remove and the room picker", async () => {
  const { mock } = setup();
  await tab(t("management.tabs.regulars"));
  await screen.findByText(t("management.regulars.empty"));
  fireEvent.change(screen.getByLabelText(t("management.regulars.label")), { target: { value: "sol" } });
  fireEvent.click(screen.getByRole("button", { name: t("management.regulars.add") }));
  expect(await screen.findByRole("alert")).toHaveProperty("textContent", t("management.error.format"));
  fireEvent.change(screen.getByLabelText(t("management.regulars.label")), { target: { value: "솔#1111" } });
  fireEvent.click(screen.getByRole("button", { name: t("management.regulars.add") }));
  await screen.findByText("솔#1111");
  expect(mock.calls).toContain("regular add guest");
  fireEvent.change(screen.getByLabelText(t("management.regulars.label")), { target: { value: "솔#1111" } });
  fireEvent.click(screen.getByRole("button", { name: t("management.regulars.add") }));
  await screen.findByText(t("management.error.already"));
  fireEvent.click(screen.getByRole("button", { name: t("management.regulars.remove") }));
  await screen.findByText(t("management.regulars.removed"));
  expect(mock.calls).toContain("regular remove guest");
  fireEvent.click(screen.getByRole("button", { name: t("management.regulars.inside") }));
  const picker = screen.getByRole("dialog", { name: t("management.regulars.inside") });
  expect(within(picker).getAllByRole("listitem")).toHaveLength(1);
  fireEvent.click(within(picker).getByRole("button", { name: t("management.regulars.add") }));
  await waitFor(() =>
    expect(screen.queryByRole("dialog", { name: t("management.regulars.inside") })).toBeNull(),
  );
});
it.each([
  ["없음#1111", "notFound"],
  ["루나#1234", "self"],
])("regulars report %s without losing input", async (name, key) => {
  setup();
  await tab(t("management.tabs.regulars"));
  const input = await screen.findByLabelText(t("management.regulars.label"));
  fireEvent.change(input, { target: { value: name } });
  fireEvent.click(screen.getByRole("button", { name: t("management.regulars.add") }));
  expect(await screen.findByRole("alert")).toHaveProperty(
    "textContent",
    t(`management.error.${key}` as "management.error.self"),
  );
  expect((input as HTMLInputElement).value).toBe(name);
});
it("regular cap disables adding and supports recovery by removing", async () => {
  setup({ regulars: 50 });
  await tab(t("management.tabs.regulars"));
  await screen.findByText(t("management.error.cap"));
  expect(screen.getByRole("button", { name: t("management.regulars.inside") })).toHaveProperty(
    "disabled",
    true,
  );
  fireEvent.click(screen.getAllByRole("button", { name: t("management.regulars.remove") })[0]!);
  await waitFor(() =>
    expect(screen.getByRole("button", { name: t("management.regulars.inside") })).toHaveProperty(
      "disabled",
      false,
    ),
  );
});
it("kick requires confirmation with cancel focus, then waits for realtime acknowledgement", async () => {
  const { world, send } = setup();
  await tab(t("management.tabs.kick"));
  fireEvent.click(screen.getByRole("radio", { name: "솔#1111" }));
  fireEvent.change(screen.getByRole("combobox", { name: t("management.kick.when") }), {
    target: { value: "30" },
  });
  fireEvent.click(screen.getByRole("button", { name: t("management.kick.continue") }));
  const dialog = screen.getByRole("dialog", { name: /내보낼까요/u });
  expect(within(dialog).getAllByRole("button")).toHaveLength(2);
  expect(document.activeElement).toBe(within(dialog).getByRole("button", { name: t("computer.cancel") }));
  fireEvent.click(within(dialog).getByRole("button", { name: t("management.kick.immediate") }));
  expect(send.mock.lastCall?.[0].body).toMatchObject({
    case: "kickFromStudio",
    value: { userId: "guest", banMinutes: 30 },
  });
  act(() =>
    world.receive(create(ServerMessageSchema, { body: { case: "kickResult", value: { userId: "guest" } } })),
  );
  expect(await screen.findByText(t("management.kick.done"))).toBeTruthy();
  expect(screen.queryByRole("dialog", { name: /내보낼까요/u })).toBeNull();
  world.dispose();
});
it("kick empty state has no selectable people", async () => {
  setup({ guests: false });
  await tab(t("management.tabs.kick"));
  expect(screen.getByText(t("management.kick.empty"))).toBeTruthy();
  expect(screen.getByRole("button", { name: t("management.kick.continue") })).toHaveProperty(
    "disabled",
    true,
  );
});
it("queue policy uses the K2Q endpoint and reports saved state", async () => {
  setup();
  await tab(t("management.tabs.queue"));
  const radio = await screen.findByRole("radio", { name: t("management.queue.OWNER_AND_REGULARS") });
  fireEvent.click(radio);
  fireEvent.click(screen.getByRole("button", { name: t("management.queue.save") }));
  await screen.findByText(t("management.saved"));
  expect(radio).toHaveProperty("checked", true);
  fireEvent.click(screen.getByRole("radio", { name: t("management.queue.ANYONE") }));
  fireEvent.click(screen.getByRole("button", { name: t("management.queue.save") }));
  await waitFor(() =>
    expect(screen.getByRole("radio", { name: t("management.queue.ANYONE") })).toHaveProperty("checked", true),
  );
});
it("queue failure preserves the authoritative selection", async () => {
  setup();
  server.use(
    http.put("*/api/studios/:id/playback/queue-policy", () =>
      HttpResponse.json({ code: "COM-429" }, { status: 429 }),
    ),
  );
  await tab(t("management.tabs.queue"));
  fireEvent.click(await screen.findByRole("radio", { name: t("management.queue.OWNER_AND_REGULARS") }));
  fireEvent.click(screen.getByRole("button", { name: t("management.queue.save") }));
  await screen.findByRole("alert");
  expect(screen.getByRole("radio", { name: t("management.queue.ANYONE") })).toHaveProperty("checked", true);
});

it("reports a kick that cannot be sent after the connection goes offline", async () => {
  const { world } = setup();
  await tab(t("management.tabs.kick"));
  fireEvent.click(screen.getByRole("radio", { name: "솔#1111" }));
  fireEvent.click(screen.getByRole("button", { name: t("management.kick.continue") }));
  act(() => world.disconnected());
  fireEvent.click(
    within(screen.getByRole("dialog", { name: /내보낼까요/u })).getByRole("button", {
      name: t("management.kick.immediate"),
    }),
  );
  expect(await screen.findByRole("alert")).toHaveProperty("textContent", t("management.kick.error"));
  world.dispose();
});

it("matches approved queue draft/save controls and always shows both explanations", async () => {
  const { mock } = setup();
  await tab(t("management.tabs.queue"));
  fireEvent.click(await screen.findByRole("radio", { name: t("management.queue.OWNER_AND_REGULARS") }));
  expect(screen.getByText(t("management.queue.descriptionANYONE"))).toBeTruthy();
  expect(screen.getByText(t("management.queue.descriptionOWNER_AND_REGULARS"))).toBeTruthy();
  expect(mock.calls).not.toContain("queue policy");
  expect(screen.getByRole("button", { name: "권한 저장" })).toBeTruthy();
});
it("matches the approved kick duration dropdown", async () => {
  setup();
  await tab(t("management.tabs.kick"));
  expect(screen.getByRole("combobox", { name: "다시 들어올 수 있는 때" })).toBeTruthy();
});

it("saving one door field preserves the other field's unsaved draft", async () => {
  const { mock } = setup();
  await tab(t("management.tabs.door"));
  const intro = await screen.findByLabelText(t("management.intro.label"));
  fireEvent.change(intro, { target: { value: "아직 저장하지 않은 소개" } });
  fireEvent.click(screen.getByRole("radio", { name: /하늘/u }));
  fireEvent.click(screen.getByRole("button", { name: t("management.plate.save") }));
  await screen.findByText(t("management.saved"));
  expect((intro as HTMLInputElement).value).toBe("아직 저장하지 않은 소개");
  fireEvent.click(screen.getByRole("radio", { name: /민트/u }));
  fireEvent.click(screen.getByRole("button", { name: t("management.intro.save") }));
  await screen.findByText(t("management.saved"));
  expect(mock.calls).toContain("door intro");
  expect(screen.getByRole("radio", { name: /민트/u })).toHaveProperty("checked", true);
});

function deferred() {
  let resolve!: () => void;
  const promise = new Promise<void>((done) => {
    resolve = done;
  });
  return { promise, resolve };
}

it("keeps intro input and its save guard disabled until a deferred save settles", async () => {
  const { client } = setup();
  await tab(t("management.tabs.door"));
  const input = (await screen.findByLabelText(t("management.intro.label"))) as HTMLInputElement;
  const initial = client.getQueryData<{ studio: Record<string, unknown> }>(["studio", "me"])!.studio;
  const received = deferred(),
    response = deferred();
  let requests = 0;
  server.use(
    http.put("*/api/me/studio/door-intro", async ({ request }) => {
      requests++;
      const { intro } = (await request.json()) as { intro: string };
      received.resolve();
      await response.promise;
      return HttpResponse.json({ ...initial, doorIntro: intro });
    }),
  );
  fireEvent.change(input, { target: { value: "first" } });
  const save = screen.getByRole("button", { name: t("management.intro.save") });
  fireEvent.click(save);
  await received.promise;
  try {
    await waitFor(() => expect(input.disabled).toBe(true));
    fireEvent.change(input, { target: { value: "second draft" } });
    expect(input.value).toBe("first");
    expect(save).toHaveProperty("disabled", true);
    fireEvent.click(save);
    expect(requests).toBe(1);
  } finally {
    response.resolve();
  }
  await screen.findByText(t("management.saved"));
  expect(input.disabled).toBe(false);
  expect(input.value).toBe("first");
});

it("keeps plate swatches and its save guard disabled until a deferred save settles", async () => {
  const { client } = setup();
  await tab(t("management.tabs.door"));
  const sky = (await screen.findByRole("radio", { name: /하늘/u })) as HTMLInputElement;
  const mint = screen.getByRole("radio", { name: /민트/u }) as HTMLInputElement;
  const initial = client.getQueryData<{ studio: Record<string, unknown> }>(["studio", "me"])!.studio;
  const received = deferred(),
    response = deferred();
  let requests = 0;
  server.use(
    http.put("*/api/me/studio/door-plate", async ({ request }) => {
      requests++;
      const { color } = (await request.json()) as { color: string };
      received.resolve();
      await response.promise;
      return HttpResponse.json({ ...initial, plateColor: color });
    }),
  );
  fireEvent.click(sky);
  const save = screen.getByRole("button", { name: t("management.plate.save") });
  fireEvent.click(save);
  await received.promise;
  try {
    await waitFor(() => expect(mint.disabled).toBe(true));
    fireEvent.click(mint);
    expect(sky.checked).toBe(true);
    expect(save).toHaveProperty("disabled", true);
    fireEvent.click(save);
    expect(requests).toBe(1);
  } finally {
    response.resolve();
  }
  await screen.findByText(t("management.saved"));
  expect(mint.disabled).toBe(false);
  expect(sky.checked).toBe(true);
});

it.each(["intro", "plate"] as const)(
  "merges overlapping field saves without DTO regression when %s responds first",
  async (first) => {
    const { client } = setup();
    await tab(t("management.tabs.door"));
    const input = await screen.findByLabelText(t("management.intro.label"));
    const initial = client.getQueryData<{ studio: Record<string, unknown> }>(["studio", "me"])!.studio;
    const plateReceived = deferred(),
      introReceived = deferred(),
      plateResponse = deferred(),
      introResponse = deferred();
    server.use(
      http.put("*/api/me/studio/door-plate", async () => {
        plateReceived.resolve();
        await plateResponse.promise;
        return HttpResponse.json({ ...initial, plateColor: "SKY" });
      }),
      http.put("*/api/me/studio/door-intro", async () => {
        introReceived.resolve();
        await introResponse.promise;
        return HttpResponse.json({ ...initial, doorIntro: "new intro" });
      }),
    );
    fireEvent.click(screen.getByRole("radio", { name: /하늘/u }));
    fireEvent.click(screen.getByRole("button", { name: t("management.plate.save") }));
    fireEvent.change(input, { target: { value: "new intro" } });
    fireEvent.click(screen.getByRole("button", { name: t("management.intro.save") }));
    await Promise.all([plateReceived.promise, introReceived.promise]);
    act(() =>
      client.setQueryData(["studio", "me"], (current: { studio: Record<string, unknown> }) => ({
        ...current,
        studio: { ...current.studio, name: "Renamed", locked: true, doorPhotoVersion: 77 },
      })),
    );
    try {
      (first === "intro" ? introResponse : plateResponse).resolve();
      await screen.findByText(t("management.saved"));
    } finally {
      plateResponse.resolve();
      introResponse.resolve();
    }
    await waitFor(() =>
      expect(
        client.getQueryData<{ studio: Record<string, unknown> }>(["studio", "me"])!.studio,
      ).toMatchObject({
        plateColor: "SKY",
        doorIntro: "new intro",
        name: "Renamed",
        locked: true,
        doorPhotoVersion: 77,
      }),
    );
  },
);

it.each(["intro", "plate"] as const)("retains the %s pending guard after leaving and reopening the door tab", async (field) => {
  const { client } = setup(); await tab(t("management.tabs.door"));
  await screen.findByLabelText(t("management.intro.label"));
  const initial = client.getQueryData<{ studio: Record<string, unknown> }>(["studio", "me"])!.studio;
  const received = deferred(), response = deferred();
  server.use(http.put(`*/api/me/studio/door-${field}`, async () => {
    received.resolve(); await response.promise;
    return HttpResponse.json({ ...initial, ...(field === "intro" ? { doorIntro: "first" } : { plateColor: "SKY" }) });
  }));
  if (field === "intro") fireEvent.change(screen.getByLabelText(t("management.intro.label")), { target: { value: "first" } });
  else fireEvent.click(screen.getByRole("radio", { name: /하늘/u }));
  fireEvent.click(screen.getByRole("button", { name: t(field === "intro" ? "management.intro.save" : "management.plate.save") }));
  await received.promise;
  await tab(t("management.tabs.regulars")); await tab(t("management.tabs.door"));
  try {
    const control = field === "intro" ? await screen.findByLabelText(t("management.intro.label")) : await screen.findByRole("radio", { name: /민트/u });
    expect(control).toHaveProperty("disabled", true);
    expect(screen.getByRole("button", { name: t(field === "intro" ? "management.intro.save" : "management.plate.save") })).toHaveProperty("disabled", true);
    await waitFor(() => expect(client.isFetching({ queryKey: ["studio", "me"] })).toBe(0));
  } finally { response.resolve(); }
  await waitFor(() => {
    if (field === "intro") expect(screen.getByLabelText(t("management.intro.label"))).toHaveProperty("value", "first");
    else expect(screen.getByRole("radio", { name: /하늘/u })).toHaveProperty("checked", true);
  });
});

it("playlist flag off has no playlist management tab", () => {
  setup();
  expect(screen.queryByRole("tab", { name: "기본 재생목록" })).toBeNull();
});

it("design flag off has no design management tab", () => {
  setup();
  expect(screen.queryByRole("tab", { name: "디자인" })).toBeNull();
});

it("phone keeps overall and category last-used items when the computer reopens", async () => {
  vi.stubGlobal("matchMedia", (q: string) => ({ matches: q.includes("max-width"), addEventListener: vi.fn(), removeEventListener: vi.fn() }));
  setup();
  await tab(t("management.tabs.door"));
  fireEvent.click(screen.getByRole("button", { name: t("management.groups.people") }));
  await tab(t("management.tabs.kick"));
  fireEvent.keyDown(document, { key: "Escape" });
  act(() => openComputer());
  expect(screen.getByRole("tab", { name: t("management.tabs.kick") }).getAttribute("aria-selected")).toBe("true");
  fireEvent.click(screen.getByRole("button", { name: t("management.groups.studio") }));
  expect(screen.getByRole("tab", { name: t("management.tabs.door") }).getAttribute("aria-selected")).toBe("true");
  vi.unstubAllGlobals();
});

it("phone hides flag-disabled items and uses only the category for a single queue item", () => {
  vi.stubGlobal("matchMedia", (q: string) => ({ matches: q.includes("max-width"), addEventListener: vi.fn(), removeEventListener: vi.fn() }));
  setup();
  expect(screen.queryByRole("tab", { name: t("management.tabs.design") })).toBeNull();
  expect(screen.queryByRole("button", { name: t("management.groups.announcements") })).toBeNull();
  fireEvent.click(screen.getByRole("button", { name: t("management.groups.music") }));
  expect(screen.queryByRole("tablist")).toBeNull();
  expect(screen.getByRole("tabpanel", { name: t("management.groups.music") })).toBeTruthy();
});


it("owner categories have decorative pixel icons and indented item guides while notices are off", () => {
  setup();
  const headings = document.querySelectorAll(".game-window-category-label");
  expect(headings).toHaveLength(3);
  for (const heading of headings) {
    expect(heading.querySelector("svg")?.getAttribute("aria-hidden")).toBe("true");
    expect(heading.nextElementSibling?.className).toBe("game-window-category-items");
  }
  expect(screen.queryByRole("tab", {name: t("management.tabs.announcements")})).toBeNull();
});
