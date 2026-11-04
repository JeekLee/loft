import { fromBinary, type ServerMessage, ServerMessageSchema } from "@loft/protocol";
import { type Browser, expect, type Page, test } from "@playwright/test";

import avatarManifest from "../../public/assets/art/avatar/avatar-manifest.json" with { type: "json" };
import ko from "../../src/shared/lib/i18n/ko.json" with { type: "json" };

import { devLogin, fetchViewer, uniqueEmail } from "./dev-login";

// Live (M2 W9): two real browsers in the same building through the real server and actor. Everything waits on what
// the page draws (`window.__LOFT_E2E__.mapView()`: the Phaser scene's avatars, bubbles and emotes) or on the DOM;
// no fixed sleeps. Positions are compared with a tolerance: remote avatars are interpolated (100 ms).
// What must NOT arrive is proven on the wire (every ServerMessage a page receives is decoded here) behind a FIFO
// barrier: the actor is single-threaded and each socket's outbound queue is FIFO, so once a page has received an
// event the actor produced later, anything the actor produced earlier for that page has already arrived.

type MapView = {
  mapId: string | null;
  prompt: { x: number; y: number } | null;
  avatars: { userId: string; name: string; x: number; y: number; bubble: string | null; emote: string | null }[];
  elevators: { x: number; y: number; width: number; height: number }[];
  doors: { target: string; slot: number | null; x: number; y: number; width: number; height: number }[];
};
type E2E = {
  __LOFT_E2E__?: {
    mapView?: () => MapView | undefined;
    mapToClient?: (x: number, y: number) => { x: number; y: number } | null | undefined;
    events?: readonly { name: string }[];
  };
};

const TOLERANCE_PX = 4;
const TILE = 32;

const mapView = (page: Page): Promise<MapView | null> =>
  page.evaluate(() => (globalThis as E2E).__LOFT_E2E__?.mapView?.() ?? null);

/** Client events that mean the real server disagreed with this page (corrections, resyncs, error replies). */
const TROUBLE = [
  "world_position_corrected",
  "world_resync_requested",
  "world_error",
  "world_snapshot_invalid",
  "world_event_out_of_scope",
];
const troubleOf = (page: Page): Promise<string[]> =>
  page.evaluate(
    (names) => ((globalThis as E2E).__LOFT_E2E__?.events ?? []).map((e) => e.name).filter((n) => names.includes(n)),
    TROUBLE,
  );

/** Every ServerMessage the page's `/ws` sockets receive, decoded, in arrival order (reconnects included). */
function recordWire(page: Page): ServerMessage[] {
  const frames: ServerMessage[] = [];
  page.on("websocket", (socket) => {
    if (!new URL(socket.url()).pathname.endsWith("/ws")) return;
    socket.on("framereceived", ({ payload }) => {
      if (typeof payload === "string") return;
      frames.push(fromBinary(ServerMessageSchema, new Uint8Array(payload)));
    });
  });
  return frames;
}

const bubblesOn = (frames: readonly ServerMessage[], text: string, from?: string) =>
  frames.filter((f) => f.body.case === "chatBubble" && f.body.value.text === text && (from === undefined || f.body.value.userId === from));

/** Opens the bubble input with Enter, says `text`, sends it with Enter. */
async function say(page: Page, text: string) {
  await blurPage(page);
  await page.keyboard.press("Enter");
  const input = page.getByRole("textbox", { name: ko.world.bubble.label });
  await input.fill(text);
  await input.press("Enter");
}

/** Takes the focus off any control, so Enter and the arrow keys reach the page (not a button). */
const blurPage = (page: Page) =>
  page.evaluate(() => (globalThis as { document?: { activeElement?: { blur?: () => void } | null } }).document?.activeElement?.blur?.());

const avatarOf = async (page: Page, userId: string) => (await mapView(page))?.avatars.find((a) => a.userId === userId) ?? null;

/** Clicks the map at a map pixel (the camera follows the viewer, so the screen point is computed right before). */
async function clickMap(page: Page, x: number, y: number) {
  const point = await page.evaluate(([px, py]) => (globalThis as E2E).__LOFT_E2E__?.mapToClient?.(px, py) ?? null, [x, y] as const);
  expect(point, "map is drawn").not.toBeNull();
  await page.mouse.click(point?.x ?? 0, point?.y ?? 0);
}

/** First login through the screens: nickname, then the avatar step, then the connected home. */
async function onboardThroughScreens(page: Page, name: string) {
  await devLogin(page, uniqueEmail("world"));
  await page.goto("/");
  await expect(page).toHaveURL(/\/onboarding$/u);
  await page.getByRole("textbox", { name: ko.nickname.label }).fill(name);
  await page.getByRole("button", { name: ko.onboarding.submit }).click();
  await page.getByRole("button", { name: ko.onboarding.saved.next }).click();
  await expect(page.getByRole("heading", { level: 1, name: ko.onboarding.avatar.title })).toBeVisible();
  await page.getByRole("button", { name: ko.onboarding.avatar.submit }).click();
  await expect(page).toHaveURL(/\/$/u);
  await expect(page.getByTestId("connection-indicator")).toHaveAttribute("data-status", "open", { timeout: 15_000 });
  return (await fetchViewer(page)).id;
}

/** Onboards through the API only (the third person: what matters is when they enter, not how). */
async function onboardThroughApi(page: Page, name: string) {
  await devLogin(page, uniqueEmail("late"));
  await page.request.get("/api/me");
  const xsrf = (await page.context().cookies()).find((c) => c.name === "XSRF-TOKEN")?.value ?? "";
  const headers = { "X-XSRF-TOKEN": xsrf };
  expect((await page.request.put("/api/me/nickname", { data: { name }, headers })).ok()).toBe(true);
  expect((await page.request.put("/api/me/avatar", { data: avatarManifest.default, headers })).ok()).toBe(true);
  return (await fetchViewer(page)).id;
}

async function newPage(browser: Browser, baseURL: string | undefined) {
  const context = await browser.newContext({ baseURL });
  return context.newPage();
}

const peopleList = (page: Page) =>
  page.getByRole("complementary", { name: ko.world.panel.label }).getByRole("list", { name: ko.world.people.listLabel });

test("two people see each other move, talk, emote and ride the elevator; a second tab takes over", async ({ browser, baseURL }) => {
  test.setTimeout(180_000);
  // Names unique per run: people from an earlier run on the same server may still be in their 10 s grace.
  const run = Math.random().toString(36).slice(2, 6);
  const [aName, bName, cName] = [`에이${run}`, `비${run}`, `씨${run}`];
  const a = await newPage(browser, baseURL);
  const b = await newPage(browser, baseURL);
  const bWire = recordWire(b);
  const aId = await onboardThroughScreens(a, aName);
  const bId = await onboardThroughScreens(b, bName);

  // Both on floor 1, each drawing the other.
  for (const page of [a, b]) {
    await expect(page.getByRole("region", { name: ko.world.map.region }).getByText("1층")).toBeVisible();
    // Contains (not equals): people from an earlier run on the same server may still be in their 10 s grace.
    await expect
      .poll(async () => (await mapView(page))?.avatars.map((v) => v.userId) ?? [], { timeout: 15_000 })
      .toEqual(expect.arrayContaining([aId, bId]));
  }
  await expect(peopleList(b).getByText(aName, { exact: true })).toBeVisible();
  await expect(peopleList(a).getByText(bName, { exact: true })).toBeVisible();

  /** A's own drawn position and B's drawing of A agree within the tolerance. */
  const bSeesA = async (expected: { x: number; y: number }) => {
    await expect
      .poll(async () => {
        const seen = await avatarOf(b, aId);
        return seen !== null && Math.abs(seen.x - expected.x) <= TOLERANCE_PX && Math.abs(seen.y - expected.y) <= TOLERANCE_PX;
      })
      .toBe(true);
  };
  const settledSelf = async () => {
    // Settled = the same drawn position on two reads in a row (polled, no fixed wait).
    let last = "";
    let settled: { x: number; y: number } | null = null;
    await expect
      .poll(async () => {
        const self = await avatarOf(a, aId);
        const key = self ? `${self.x},${self.y}` : "";
        const same = key !== "" && key === last;
        last = key;
        if (same && self) settled = { x: self.x, y: self.y };
        return same;
      })
      .toBe(true);
    return settled ?? { x: 0, y: 0 };
  };

  // Keyboard: walk right until A has moved at least a tile, then stop.
  const start = await settledSelf();
  await blurPage(a);
  await a.keyboard.down("ArrowRight");
  await expect.poll(async () => ((await avatarOf(a, aId))?.x ?? start.x) - start.x).toBeGreaterThanOrEqual(TILE);
  await a.keyboard.up("ArrowRight");
  const afterKeys = await settledSelf();
  expect(afterKeys.x).toBeGreaterThan(start.x);
  await bSeesA(afterKeys);

  // Click: walk to the centre of the cell (2, 4) on the hall's open row (maps/conformance/hall-1f.walk.json).
  const clickTarget = { x: 2 * TILE + TILE / 2, y: 4 * TILE + TILE / 2 };
  await clickMap(a, clickTarget.x, clickTarget.y);
  await expect
    .poll(async () => {
      const self = await avatarOf(a, aId);
      return self !== null && Math.abs(self.x - clickTarget.x) <= TOLERANCE_PX && Math.abs(self.y - clickTarget.y) <= TOLERANCE_PX;
    })
    .toBe(true);
  await bSeesA(await settledSelf());

  // A speech bubble: B sees it over A, and it goes away after its time.
  const text = "말풍선은 같은 층에 있는 사람에게만 잠깐 보이고 사라져요. 나중에 들어온 사람은 지난 말을 보지 못해요. 끝까지 읽어 주세요!!";
  expect([...text].length).toBeLessThanOrEqual(80);
  const shownMs = Math.min(4000 + 50 * [...text].length, 8000);
  await say(a, text);
  await expect.poll(async () => (await avatarOf(b, aId))?.bubble).toBe(text);
  const shownAt = Date.now();
  await expect.poll(async () => (await avatarOf(b, aId))?.bubble ?? null, { timeout: shownMs + 5000 }).toBeNull();
  expect(Date.now() - shownAt).toBeGreaterThan(shownMs - 2000);
  expect(bubblesOn(bWire, text, aId)).toHaveLength(1);

  // A person who comes in afterwards never receives the old bubble (the server keeps none, review W9 I2): C joins,
  // then A speaks again as the barrier; once C has that one, C would already have any replay of the first.
  const c = await newPage(browser, baseURL);
  const cWire = recordWire(c);
  const cId = await onboardThroughApi(c, cName);
  await c.goto("/");
  await expect.poll(async () => (await avatarOf(c, aId)) !== null, { timeout: 15_000 }).toBe(true);
  await expect.poll(async () => (await avatarOf(b, cId)) !== null).toBe(true);
  const later = "이건 나중에 온 사람도 들어요";
  await say(a, later);
  await expect.poll(() => bubblesOn(cWire, later, aId).length).toBe(1);
  await expect.poll(async () => (await avatarOf(c, aId))?.bubble).toBe(later);
  expect(bubblesOn(cWire, text)).toHaveLength(0);
  expect(await troubleOf(c)).toEqual([]);
  await c.context().close();

  // An emote: B sees it over A.
  await a.getByRole("button", { name: ko.world.emote.thumbsUp }).click();
  await expect.poll(async () => (await avatarOf(b, aId))?.emote).toBe("👍");

  // The elevator: click it (A walks there and the dialog opens), floor 2 has four empty studio slots.
  const rideToFloor2 = async (page: Page) => {
    const lift = (await mapView(page))?.elevators[0];
    expect(lift, "hall-1f has an elevator").toBeDefined();
    await clickMap(page, (lift?.x ?? 0) + (lift?.width ?? 0) / 2, (lift?.y ?? 0) + (lift?.height ?? 0) / 2);
    const dialog = page.getByRole("dialog", { name: ko.world.elevator.title });
    await expect(dialog).toBeVisible({ timeout: 15_000 });
    const floor2 = dialog.getByRole("button", { name: ko.world.elevator.go.replace("{{number}}", "2") });
    await expect(floor2.getByText(ko.world.elevator.emptySlot, { exact: true })).toHaveCount(4);
    await floor2.click();
    await expect(dialog).toHaveCount(0);
    await expect(page.getByRole("region", { name: ko.world.map.region }).getByText("2층")).toBeVisible();
    await expect.poll(async () => (await mapView(page))?.mapId).toBe("floor-template");
  };
  await rideToFloor2(a);

  // A is on floor 2 (the floor template: four studio doors), B sees A leave floor 1.
  const upstairs = await mapView(a);
  expect(upstairs?.doors.filter((d) => d.target.startsWith("studio:")).length).toBe(4);
  // The avatars are drawn on the frame after the floor: wait for A, exactly once.
  await expect.poll(async () => (await mapView(a))?.avatars.filter((v) => v.userId === aId).length).toBe(1);
  expect((await mapView(a))?.avatars.some((v) => v.userId === bId)).toBe(false);
  await expect.poll(async () => await avatarOf(b, aId)).toBeNull();
  await expect(peopleList(b).getByText(aName, { exact: true })).toHaveCount(0);

  // A door of a slot nobody has been allocated says so (M4, VITE_FEATURE_STUDIOS on; click it: A walks onto it).
  const door = upstairs?.doors.find((d) => d.slot === 1);
  expect(door).toBeDefined();
  await clickMap(a, (door?.x ?? 0) + (door?.width ?? 0) / 2, (door?.y ?? 0) + (door?.height ?? 0) / 2);
  await expect(a.getByText(ko.world.studio.error.empty)).toBeVisible({ timeout: 15_000 });
  // Standing on it, the "E or tap to open" prompt is drawn over that door (doors never open by walking on).
  await expect
    .poll(async () => (await mapView(a))?.prompt ?? null)
    .toEqual({ x: Math.round((door?.x ?? 0) + (door?.width ?? 0) / 2), y: Math.round(door?.y ?? 0) - 2 });

  // A bubble on floor 2 never reaches B on floor 1 (review W9 I1). A draws it, so the actor has broadcast it; then B
  // speaks on floor 1 as the barrier. Once B has received its own bubble, a leaked floor-2 frame would be there too.
  const upstairsText = "2층에서만 들리는 말";
  await say(a, upstairsText);
  await expect.poll(async () => (await avatarOf(a, aId))?.bubble).toBe(upstairsText);
  const barrier = "1층 장벽";
  await say(b, barrier);
  await expect.poll(() => bubblesOn(bWire, barrier, bId).length).toBe(1);
  expect(bubblesOn(bWire, upstairsText)).toHaveLength(0);
  expect(bWire.filter((f) => f.scope?.floorId === "2"), "no floor-2 frame reached B on floor 1").toHaveLength(0);

  // The real server accepted every Move of the keyboard, click and elevator walks (no corrections, R32) and
  // neither page saw a seq gap, an out-of-scope event or an error reply.
  expect(await troubleOf(a)).toEqual([]);
  expect(await troubleOf(b)).toEqual([]);

  // B joins A on floor 2, then a second tab of A takes the world over (4409, R27/R33): the first tab says so, and
  // B, watching, sees the same single A carry on — no PresenceLeft/PresenceJoined for A (review W9 M3).
  await rideToFloor2(b);
  await expect.poll(async () => (await mapView(b))?.avatars.filter((v) => v.userId === aId).length).toBe(1);
  const beforeTakeover = bWire.length;
  const a2 = await a.context().newPage();
  await a2.goto("/");
  await expect(a.getByRole("alert").getByText(ko.connection.replaced.body)).toBeVisible({ timeout: 15_000 });
  await expect(a.getByRole("button", { name: ko.connection.replaced.useHere })).toBeVisible();
  await expect(a2.getByRole("region", { name: ko.world.map.region }).getByText("2층")).toBeVisible({ timeout: 15_000 });
  await expect.poll(async () => (await mapView(a2))?.avatars.filter((v) => v.userId === aId).length, { timeout: 15_000 }).toBe(1);
  const fromNewTab = "새 탭에서 한 말";
  await say(a2, fromNewTab);
  await expect.poll(() => bubblesOn(bWire, fromNewTab, aId).length).toBe(1);
  const presenceOfA = bWire
    .slice(beforeTakeover)
    .filter(
      (f) =>
        (f.body.case === "presenceLeft" && f.body.value.userId === aId) ||
        (f.body.case === "presenceJoined" && f.body.value.presence?.userId === aId),
    );
  expect(presenceOfA, "the takeover moves A without a leave or a join").toHaveLength(0);
  expect((await mapView(b))?.avatars.filter((v) => v.userId === aId).length).toBe(1);
  await expect(peopleList(b).getByText(aName, { exact: true })).toHaveCount(1);
  await expect(peopleList(a2).getByText(aName, { exact: true })).toHaveCount(1);
  expect(await troubleOf(b)).toEqual([]);

  await a.context().close();
  await b.context().close();
});
