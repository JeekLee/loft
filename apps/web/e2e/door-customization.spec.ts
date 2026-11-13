import { StudioSlotState } from "@loft/protocol";
import { expect, test, type Page } from "./hermetic-fixtures";
import { fakeWorld, gotoWorld } from "./support";
import avatarManifest from "../public/assets/art/avatar/avatar-manifest.json" with { type: "json" };
import { color } from "../src/shared/ui/tokens/color";
import { contrastRatio } from "../src/shared/ui/tokens/contrast";
import ko from "../src/shared/lib/i18n/ko.json" with { type: "json" };
const mockDoorPhotoPng = Buffer.from("iVBORw0KGgoAAAANSUhEUgAAABQAAAAUCAIAAAAC64paAAAAUklEQVR4nGPMm/aMAQlM/BaGzH0btQCZ23RlDjKXiYECMEQ1M/7vsUHm4w8hhjt5VLN5iGpmfPPsDjIffwihpb8h6meKNLOQFEJo6W+I+pkizQChJx15jYZ0NAAAAABJRU5ErkJggg==", "base64");
type Bounds = { x: number; y: number; width: number; height: number };
type MapView = { camera: { zoom: number } | null; mapId: string | null; slots: { sprite: string; photoKey: string | null; photoRect: Bounds | null; depths: { image: number; plate: number | null; photo: number | null; fill: number | null } }[];
  prompt: { bounds: Bounds } | null; doorIntro: { text: string; fullText: string; bounds: Bounds } | null };

test.use({ hasTouch: true });

const viewportFor = (width: number) => ({ width, height: width === 412 ? 915 : width === 2560 ? 1440 : 1080 });
const slot = { slot: 1, studioId: "sky", name: "새벽작업실", state: StudioSlotState.OCCUPIED, plateColor: "SKY", intro: "새벽까지 천천히, 같이 곡을 만들어요.", photoVersion: 1n };

/** Corridor (floor 2) with the customized door in slot 1; `update` broadcasts a slot change and keeps it for resyncs. */
async function corridor(page: Page, width: number) {
  await page.setViewportSize(viewportFor(width));
  await page.route("**/api/me", route => route.fulfill({ json: { id: "me", email: "luna@example.com", role: "USER", onboarding: "COMPLETE", nickname: { name: "루나", tag: "1234", display: "루나#1234" }, avatar: avatarManifest.default } }));
  await page.route("**/api/voice/token", route => route.fulfill({ status: 404, json: { code: "VOC-001" } }));
  await page.route("**/api/me/studio", route => route.fulfill({ json: { studio: null, application: null } }));
  const photoRequests: string[] = [];
  await page.route("**/api/studios/*/door-photo?*", route => {
    photoRequests.push(route.request().url());
    return route.fulfill({ contentType: "image/png", body: Buffer.from(mockDoorPhotoPng) });
  });
  let seq = 1n;
  let current = { ...slot };
  const world = await fakeWorld(page, {
    snapshot: () => ({
      seq, selfUserId: "me", floor: { floorId: "2", number: 2, mapId: "floor-template" },
      presences: [{ userId: "me", displayName: "루나", tag: "1234", appearance: avatarManifest.default, x: 144, y: 112 }],
      slots: [current, { slot: 2, studioId: "mint", name: "LOFT 7", state: StudioSlotState.OCCUPIED, intro: "가벼운 잼과 데모를 나눠요." },
        { slot: 3, studioId: "secret", name: "비밀 작업실", state: StudioSlotState.LOCKED, plateColor: "PINK", photoVersion: 1n, intro: "오늘은 조용히 작업해요." }, { slot: 4, state: StudioSlotState.EMPTY }],
    }),
  });
  const update = (photoVersion: bigint, intro = slot.intro, plateColor = "SKY") => {
    current = { ...slot, photoVersion, intro, plateColor };
    world.send({ scope: { worldId: "loft", floorId: "2" }, seq: ++seq, body: { case: "studioSlotUpdated", value: { slot: current } } });
  };
  await gotoWorld(page, { mapId: "floor-template" });
  return { update, photoRequests };
}
const view = (page: Page) => page.evaluate(() => (window as unknown as { __LOFT_E2E__?: { mapView?(): MapView } }).__LOFT_E2E__?.mapView?.());

for (const width of [1920, 412, 2560]) {
  test(`customized corridor photo, plate and intro at ${width}`, async ({ page }, info) => {
    await corridor(page, width);
    await expect.poll(async () => (await view(page))?.slots[0]?.photoKey).toBe("door-photo:sky:1");
    // One read for the static checks (each read is a round trip into a busy page, M21 F04).
    const drawn = (await view(page))!;
    expect(drawn.camera?.zoom).toBe(width === 412 ? 2 : width === 2560 ? 4 : 3);
    // Assert actual Phaser depths, including the engine-created photo and plate fill.
    for (const door of drawn.slots) {
      for (const depth of Object.values(door.depths)) {
        if (depth !== null) expect(depth).toBeLessThan(1000); // avatarDepth(0), the lowest walkable depth
      }
    }
    expect(drawn.slots.map(s => s.sprite)).toEqual(["studio-door-occupied-sky", "studio-door-occupied-mint", "studio-door-locked-pink", "studio-door-empty"]);
    expect(drawn.slots[0]?.photoRect).toEqual({ x: 134, y: 50, width: 20, height: 20 });
    await expect.poll(async () => (await view(page))?.doorIntro?.fullText).toBe(slot.intro);
    const report = page.getByRole("button", { name: ko.world.map.reportDoorPhoto, exact: true });
    // The report submission spec covers keyboard/touch activation; this scenario checks door rendering.
    await report.focus();
    await expect(report).toBeFocused();
    expect((await view(page))?.mapId).toBe("floor-template");
    await report.blur();
    const rendered = (await view(page))!;
    const pill = rendered.doorIntro!.bounds;
    const prompt = rendered.prompt!.bounds;
    expect(pill.x).toBeGreaterThanOrEqual(0);
    expect(pill.x + pill.width).toBeLessThanOrEqual(width);
    expect(pill.y + pill.height <= prompt.y || prompt.y + prompt.height <= pill.y).toBe(true);
    await page.screenshot({ path: info.outputPath(`door-corridor-${width}.png`) });
  });

  // M21 F04: the live replacement flow (each step a round trip into a page whose full-size canvas keeps the CPU busy at
  // these widths) is split from the rendering checks above and into one test per replacement, so each stays well
  // inside the unchanged 30 s test budget under CPU contention. Assertion mapping: A2-report.md.
  test(`live replacement draws photo v2 and truncates a long intro at ${width}`, async ({ page }, info) => {
    const { update, photoRequests } = await corridor(page, width);
    await longIntroWithPhotoV2(page, update);
    await expect.poll(async () => (await view(page))?.doorIntro?.text.endsWith("…")).toBe(true);
    await page.screenshot({ path: info.outputPath(`door-intro-long-${width}.png`) });
    expect(photoRequests.filter(url => url.includes("/sky/")).length).toBe(2);
  });

  test(`live replacement keeps photo v2 and shows the full intro at ${width}`, async ({ page }, info) => {
    const { update, photoRequests } = await corridor(page, width);
    await longIntroWithPhotoV2(page, update);
    await fullIntroTooltip(page, update, width, 2n, info.outputPath(`door-intro-full-photo-${width}.png`));
    // Photo v1 and v2 once each: the repeated v2 update does not fetch again.
    expect(photoRequests.filter(url => url.includes("/sky/")).length).toBe(2);
  });

  test(`live replacement removes the photo and still shows the full intro at ${width}`, async ({ page }, info) => {
    const { update, photoRequests } = await corridor(page, width);
    await longIntroWithPhotoV2(page, update);
    await fullIntroTooltip(page, update, width, 0n, info.outputPath(`door-intro-full-only-${width}.png`));
    // Version 0 (no photo) never fetches.
    expect(photoRequests.filter(url => url.includes("/sky/")).length).toBe(2);
  });

  test(`live replacement keeps an intro without photo, then clears it at ${width}`, async ({ page }) => {
    const { update, photoRequests } = await corridor(page, width);
    await longIntroWithPhotoV2(page, update);
    const report = page.getByRole("button", { name: ko.world.map.reportDoorPhoto, exact: true });
    update(0n, "소개만 남아요");
    await expect.poll(async () => (await view(page))?.slots[0]?.photoKey).toBeNull();
    await expect(report).toBeHidden();
    await expect.poll(async () => (await view(page))?.doorIntro?.fullText).toBe("소개만 남아요");
    update(0n, "");
    await expect.poll(async () => (await view(page))?.doorIntro).toBeNull();
    expect(photoRequests.filter(url => url.includes("/sky/")).length).toBe(2);
  });
}

type Update = (version: bigint, intro?: string, plateColor?: string) => void;
const fullIntro = "아침부터 밤까지 함께 음악을 만들고 듣는 작업실이에요. 편하게 들러서 좋아하는 곡과 새로운 데모를 나눠 주세요.";

/** From the drawn v1 photo, photo v2 and a long intro arrive live and photo v2 is drawn. */
async function longIntroWithPhotoV2(page: Page, update: Update) {
  await expect.poll(async () => (await view(page))?.slots[0]?.photoKey).toBe("door-photo:sky:1");
  update(2n, "아주 긴 소개입니다. ".repeat(8));
  await expect.poll(async () => (await view(page))?.slots[0]?.photoKey).toBe("door-photo:sky:2");
}

/** The truncated intro opens in full (keyboard at 1920, touch otherwise), photo `version` 2 kept or 0 removed. */
async function fullIntroTooltip(page: Page, update: Update, width: number, version: bigint, screenshot: string) {
  const report = page.getByRole("button", { name: ko.world.map.reportDoorPhoto, exact: true });
  update(version, fullIntro);
  // Full intro, photo kept/removed and the truncated pill, read together (one round trip per poll, M21 F04).
  await expect.poll(async () => {
    const now = await view(page);
    return { fullText: now?.doorIntro?.fullText, photoKey: now?.slots[0]?.photoKey, truncated: now?.doorIntro?.text.endsWith("…") };
  }).toEqual({ fullText: fullIntro, photoKey: version > 0 ? "door-photo:sky:2" : null, truncated: true });
  const readIntro = page.getByRole("button", { name: ko.world.map.readDoorIntro, exact: true });
  await expect(readIntro).toBeVisible({ timeout: 2000 });
  if (width === 1920) {
    for (let n = 0; n < 30 && !await readIntro.evaluate(el => el === document.activeElement); n++) await page.keyboard.press("Tab");
    await expect(readIntro).toBeFocused();
  } else await readIntro.tap();
  const fullText = page.getByRole("tooltip");
  await expect(fullText).toBeVisible();
  await expect(fullText).toHaveText(fullIntro);
  expect(await fullText.evaluate(el => getComputedStyle(el).opacity)).toBe("1");
  const bounds = (await fullText.boundingBox())!;
  expect(bounds.height).toBeGreaterThan(20);
  expect(bounds.x).toBeGreaterThanOrEqual(0);
  expect(bounds.x + bounds.width).toBeLessThanOrEqual(width);
  const promptBounds = (await view(page))!.prompt!.bounds;
  expect(bounds.x + bounds.width <= promptBounds.x || bounds.x >= promptBounds.x + promptBounds.width || bounds.y + bounds.height <= promptBounds.y || bounds.y >= promptBounds.y + promptBounds.height).toBe(true);
  if (version > 0) await expect(report).toBeVisible();
  else await expect(report).toBeHidden();
  await page.screenshot({ path: screenshot });
  if (width === 1920) {
    await page.keyboard.press("Escape");
    await expect(fullText).toBeHidden();
    await page.keyboard.press("Enter");
    await expect(fullText).toBeVisible();
    await readIntro.blur();
  } else {
    await readIntro.tap();
  }
  await expect(fullText).toBeHidden();
}

// M21 F04: the plate palette census (sprite swap, clipped screenshot of the real composited canvas, pixel census) is
// ~3–4 s per colour under CPU contention; eight of them inside the corridor test above exceeded the 30 s test budget.
// One test per colour keeps every assertion and the per-test budget unchanged.
for (const width of [1920, 412, 2560]) {
  for (const plateColor of ["VIOLET", "MINT", "AMBER", "PINK", "SKY", "ORANGE", "LEAF", "BONE"]) {
    test(`door plate ${plateColor} keeps its approved colour on the composited corridor at ${width}`, async ({ page }, info) => {
      const { update } = await corridor(page, width);
      update(1n, slot.intro, plateColor);
      await expect.poll(async () => (await view(page))?.slots[0]?.sprite).toBe(`studio-door-occupied${plateColor === "VIOLET" ? "" : `-${plateColor.toLowerCase()}`}`);
      const clip = await page.evaluate(() => {
        const map = (window as unknown as { __LOFT_E2E__: { mapToClient(x: number, y: number): { x: number; y: number } } }).__LOFT_E2E__;
        const a = map.mapToClient(133, 38), b = map.mapToClient(155, 46);
        return { x: a.x, y: a.y, width: b.x - a.x, height: b.y - a.y };
      });
      const png = await page.screenshot({ path: info.outputPath(`plate-${plateColor}.png`), clip });
      const pixels = await page.evaluate(async bytes => {
        const bitmap = await createImageBitmap(new Blob([Uint8Array.from(bytes)], { type: "image/png" }));
        const canvas = document.createElement("canvas");
        canvas.width = bitmap.width; canvas.height = bitmap.height;
        const ctx = canvas.getContext("2d")!;
        ctx.drawImage(bitmap, 0, 0); bitmap.close();
        const rgba = ctx.getImageData(0, 0, canvas.width, canvas.height).data;
        const counts: Record<string, number> = {};
        for (let i = 0; i < rgba.length; i += 4) {
          const hex = "#" + [rgba[i]!, rgba[i + 1]!, rgba[i + 2]!].map(v => v.toString(16).padStart(2, "0")).join("");
          counts[hex] = (counts[hex] ?? 0) + 1;
        }
        return { dominant: Object.keys(counts).sort((a, b) => counts[b]! - counts[a]!)[0]!, counts };
      }, [...png]);
      const approved = color.doorPlate[plateColor as keyof typeof color.doorPlate];
      // Real Chromium compositing, including all lamps and the night layer: a grey palette must fail.
      expect(pixels.dominant).toBe(approved);
      expect(pixels.counts[color.bg]).toBeGreaterThan(0);
      expect(contrastRatio(pixels.dominant, color.bg)).toBeGreaterThanOrEqual(4.5);
    });
  }
}
