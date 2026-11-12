import { create, ServerMessageSchema, toBinary, ClientMessageSchema, fromBinary, StudioSlotState } from "@loft/protocol";
import { waitForFirstMap, expect, test } from "./hermetic-fixtures";
import { answerPing } from "./pong";
import avatarManifest from "../public/assets/art/avatar/avatar-manifest.json" with { type: "json" };
import { color } from "../src/shared/ui/tokens/color";
import { contrastRatio } from "../src/shared/ui/tokens/contrast";
import ko from "../src/shared/lib/i18n/ko.json" with { type: "json" };
const mockDoorPhotoPng = Buffer.from("iVBORw0KGgoAAAANSUhEUgAAABQAAAAUCAIAAAAC64paAAAAUklEQVR4nGPMm/aMAQlM/BaGzH0btQCZ23RlDjKXiYECMEQ1M/7vsUHm4w8hhjt5VLN5iGpmfPPsDjIffwihpb8h6meKNLOQFEJo6W+I+pkizQChJx15jYZ0NAAAAABJRU5ErkJggg==", "base64");
type Bounds = { x: number; y: number; width: number; height: number };
type MapView = { camera: { zoom: number } | null; mapId: string | null; slots: { sprite: string; photoKey: string | null; photoRect: Bounds | null; depths: { image: number; plate: number | null; photo: number | null; fill: number | null } }[];
  prompt: { bounds: Bounds } | null; doorIntro: { text: string; fullText: string; bounds: Bounds } | null };

test.use({ hasTouch: true });

for (const width of [1920, 412, 2560]) {
  test(`customized corridor photo, plate, intro and live replacement at ${width}`, async ({ page }, info) => {
    await page.setViewportSize({ width, height: width === 412 ? 915 : width === 2560 ? 1440 : 1080 });
    await page.route("**/api/me", route => route.fulfill({ json: { id: "me", email: "luna@example.com", role: "USER", onboarding: "COMPLETE", nickname: { name: "루나", tag: "1234", display: "루나#1234" }, avatar: avatarManifest.default } }));
    await page.route("**/api/voice/token", route => route.fulfill({ status: 404, json: { code: "VOC-001" } }));
    await page.route("**/api/me/studio", route => route.fulfill({ json: { studio: null, application: null, notices: [] } }));
    const photoRequests: string[] = [];
    await page.route("**/api/studios/*/door-photo?*", route => {
      photoRequests.push(route.request().url());
      return route.fulfill({ contentType: "image/png", body: Buffer.from(mockDoorPhotoPng) });
    });
    const slot = { slot: 1, studioId: "sky", name: "새벽작업실", state: StudioSlotState.OCCUPIED, plateColor: "SKY", intro: "새벽까지 천천히, 같이 곡을 만들어요.", photoVersion: 1n };
    let update!: (version: bigint, intro?: string, plateColor?: string) => void;
    await page.routeWebSocket(/\/ws$/, ws => {
      const send = (message: Parameters<typeof create<typeof ServerMessageSchema>>[1]) => ws.send(Buffer.from(toBinary(ServerMessageSchema, create(ServerMessageSchema, message))));
      let seq = 1n;
      update = (photoVersion, intro = slot.intro, plateColor = "SKY") => send({ scope: { worldId: "loft", floorId: "2" }, seq: ++seq, body: { case: "studioSlotUpdated", value: { slot: { ...slot, photoVersion, intro, plateColor } } } });
      ws.onMessage(data => {
        if (typeof data === "string" || answerPing(ws, data)) return;
        if (fromBinary(ClientMessageSchema, new Uint8Array(data)).body.case === "joinWorld") send({ scope: { worldId: "loft", floorId: "2" }, body: { case: "snapshot", value: {
          seq, selfUserId: "me", floor: { floorId: "2", number: 2, mapId: "floor-template" },
          presences: [{ userId: "me", displayName: "루나", tag: "1234", appearance: avatarManifest.default, x: 144, y: 112 }],
          slots: [slot, { slot: 2, studioId: "mint", name: "LOFT 7", state: StudioSlotState.OCCUPIED, intro: "가벼운 잼과 데모를 나눠요." },
            { slot: 3, studioId: "secret", name: "비밀 작업실", state: StudioSlotState.LOCKED, plateColor: "PINK", photoVersion: 1n, intro: "오늘은 조용히 작업해요." }, { slot: 4, state: StudioSlotState.EMPTY }],
        } } });
      });
    });
    const view = () => page.evaluate(() => (window as unknown as { __LOFT_E2E__?: { mapView?(): MapView } }).__LOFT_E2E__?.mapView?.());
    await page.goto("/");
    await waitForFirstMap(page, "floor-template");
    await expect.poll(async () => (await view())?.slots[0]?.photoKey).toBe("door-photo:sky:1");
    expect((await view())?.camera?.zoom).toBe(width === 412 ? 2 : width === 2560 ? 4 : 3);
    // Assert actual Phaser depths, including the engine-created photo and plate fill.
    for (const door of (await view())!.slots) {
      for (const depth of Object.values(door.depths)) {
        if (depth !== null) expect(depth).toBeLessThan(1000); // avatarDepth(0), the lowest walkable depth
      }
    }
    expect((await view())?.slots.map(s => s.sprite)).toEqual(["studio-door-occupied-sky", "studio-door-occupied-mint", "studio-door-locked-pink", "studio-door-empty"]);
    expect((await view())?.slots[0]?.photoRect).toEqual({ x: 134, y: 50, width: 20, height: 20 });
    await expect.poll(async () => (await view())?.doorIntro?.fullText).toBe(slot.intro);
    const report = page.getByRole("button", { name: ko.world.map.reportDoorPhoto, exact: true });
    // The report submission spec covers keyboard/touch activation; this scenario checks door rendering.
    await report.focus();
    await expect(report).toBeFocused();
    expect((await view())?.mapId).toBe("floor-template");
    await report.blur();
    const rendered = (await view())!;
    const pill = rendered.doorIntro!.bounds;
    const prompt = rendered.prompt!.bounds;
    expect(pill.x).toBeGreaterThanOrEqual(0);
    expect(pill.x + pill.width).toBeLessThanOrEqual(width);
    expect(pill.y + pill.height <= prompt.y || prompt.y + prompt.height <= pill.y).toBe(true);
    await page.screenshot({ path: info.outputPath(`door-corridor-${width}.png`) });
    {
      for (const plateColor of ["VIOLET", "MINT", "AMBER", "PINK", "SKY", "ORANGE", "LEAF", "BONE"]) {
        update(1n, slot.intro, plateColor);
        await expect.poll(async () => (await view())?.slots[0]?.sprite).toBe(`studio-door-occupied${plateColor === "VIOLET" ? "" : `-${plateColor.toLowerCase()}`}`);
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
      }
    }
    update(2n, "아주 긴 소개입니다. ".repeat(8));
    await expect.poll(async () => (await view())?.slots[0]?.photoKey).toBe("door-photo:sky:2");
    await expect.poll(async () => (await view())?.doorIntro?.text.endsWith("…")).toBe(true);
    await page.screenshot({ path: info.outputPath(`door-intro-long-${width}.png`) });
    const fullIntro = "아침부터 밤까지 함께 음악을 만들고 듣는 작업실이에요. 편하게 들러서 좋아하는 곡과 새로운 데모를 나눠 주세요.";
    for (const version of [2n, 0n]) {
      update(version, fullIntro);
      await expect.poll(async () => (await view())?.doorIntro?.fullText).toBe(fullIntro);
      await expect.poll(async () => (await view())?.slots[0]?.photoKey).toBe(version > 0 ? "door-photo:sky:2" : null);
      await expect.poll(async () => (await view())?.doorIntro?.text.endsWith("…")).toBe(true);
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
      const promptBounds = (await view())!.prompt!.bounds;
      expect(bounds.x + bounds.width <= promptBounds.x || bounds.x >= promptBounds.x + promptBounds.width || bounds.y + bounds.height <= promptBounds.y || bounds.y >= promptBounds.y + promptBounds.height).toBe(true);
      if (version > 0) await expect(report).toBeVisible();
      else await expect(report).toBeHidden();
      await page.screenshot({ path: info.outputPath(`door-intro-full-${version > 0 ? "photo" : "only"}-${width}.png`) });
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
    update(0n, "소개만 남아요");
    await expect.poll(async () => (await view())?.slots[0]?.photoKey).toBeNull();
    await expect(report).toBeHidden();
    await expect.poll(async () => (await view())?.doorIntro?.fullText).toBe("소개만 남아요");
    update(0n, "");
    await expect.poll(async () => (await view())?.doorIntro).toBeNull();
    expect(photoRequests.filter(url => url.includes("/sky/")).length).toBe(2);
  });
}
