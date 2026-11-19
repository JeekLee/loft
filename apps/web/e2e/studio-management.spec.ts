import { selectComputerTab } from "./computer-navigation";
import { StudioKind, StudioExitReason } from "@loft/protocol";
import { expect, test, type Page, type TestInfo } from "./hermetic-fixtures";
import avatar from "../public/assets/art/avatar/avatar-manifest.json" with { type: "json" };
import ko from "../src/shared/lib/i18n/ko.json" with { type: "json" };
import { fakeWorld, gotoWorld, reloadWorld, waitForPrompt, type FakeWorld, type ServerBody } from "./support";
const k = ko.management;
const evidence = (info: TestInfo, name: string) =>
  process.env.LOFT_K4_EVIDENCE_DIR
    ? `${process.env.LOFT_K4_EVIDENCE_DIR}/${name}.png`
    : info.outputPath(`${name}.png`);
const capture = async (page: Page, info: TestInfo, name: string, size: number) => {
  await page.evaluate(() => document.fonts.ready);
  await page.locator(".centre-notice").evaluateAll(async (elements) => {
    await Promise.all(
      elements
        .flatMap((element) => element.getAnimations())
        .map((animation) => animation.finished.catch(() => undefined)),
    );
  });
  await page.screenshot({ path: evidence(info, `${name}-${size}`) });
};
type Regular = { userId: string; name: string; tag: string; addedAt: string };
function fixture() {
  const studio = {
    id: "studio-1",
    name: "새벽작업실",
    floor: 2,
    slot: 1,
    locked: false,
    intro: "",
    plateColor: null as string | null,
    doorIntro: "",
    doorPhotoVersion: 0,
  };
  let regulars: Regular[] = [],
    photo: Buffer | null = null,
    error: { path: string; code: string; status: number } | null = null,
    policy = "ANYONE";
  let uploadDelay = 0;
  let roomSeq = 1n;
  const worlds = new Map<string, FakeWorld>();
  // Current room state for join/resync snapshots: who is still inside, and whether the guest is still listed.
  const outside = new Set<string>();
  let guestListed = true;
  const uploads: Buffer[] = [];
  const person = (userId: string, name: string) => ({
    userId,
    displayName: name,
    tag: userId === "me" ? "1234" : "1111",
    appearance: avatar.default,
    x: userId === "me" ? 126 : 158,
    y: 80,
    facing: 1,
  });
  const room = () => ({
    studioId: studio.id,
    name: studio.name,
    ownerUserId: "me",
    kind: StudioKind.ALLOCATED,
    locked: studio.locked,
    floorId: "2",
    slot: 1,
  });
  const snapshot = (self: string, inside = true) => ({
    seq: roomSeq,
    selfUserId: self,
    floor: { floorId: "2", number: 2, mapId: inside ? "studio" : "floor-template" },
    studio: inside ? room() : undefined,
    presences: inside
      ? [person("me", "루나"), ...(guestListed ? [person("guest", "솔")] : [])]
      : [{ ...person(self, "솔"), x: 144, y: 160 }],
  });
  const send = (id: string, message: ServerBody) => worlds.get(id)?.send(message);
  const playback = () => ({
    channelId: "studio:studio-1",
    version: 1,
    nowPlaying: null,
    upcoming: [],
    listenerDelayMs: 800,
    queuePolicy: policy,
  });
  async function start(page: Page, self = "me", info = false) {
    await page.route("**/api/**", async (route) => {
      const url = new URL(route.request().url()),
        path = url.pathname,
        method = route.request().method();
      // M22: the ✉ badge list is answered by the hermetic default stub.
      if (path.startsWith("/api/me/notifications") || path.startsWith("/api/me/conversations")) return route.fallback();
      if (!path.startsWith("/api/")) return route.fallback();
      if (path.endsWith("/announcements")) return route.fallback();
      if (error && path.endsWith(error.path))
        return route.fulfill({ status: error.status, json: { code: error.code } });
      if (path === "/api/me")
        return route.fulfill({
          json: {
            id: self,
            email: `${self}@example.com`,
            role: "USER",
            onboarding: "COMPLETE",
            nickname: {
              name: self === "me" ? "루나" : "솔",
              tag: self === "me" ? "1234" : "1111",
              display: self === "me" ? "루나#1234" : "솔#1111",
            },
            avatar: avatar.default,
          },
        });
      if (path.endsWith("/playlist")) return route.fulfill({ json: { studioId: "studio-1", items: [], max: 50, nowPlayingItemId: null } });
      if (path === "/api/voice/token") return route.fulfill({ status: 404, json: { code: "VOC-001" } });
      if (path === "/api/me/studio")
        return route.fulfill({
          json: { studio: self === "me" ? studio : null, application: null },
        });
      if (path === "/api/studios/studio-1")
        return route.fulfill({
          json: {
            ...studio,
            kind: "ALLOCATED",
            floorNumber: 2,
            owner: { name: "루나", tag: "1234" },
            viewerIsRegular: false,
          },
        });
      if (path.endsWith("/playback/queue-policy")) {
        policy = route.request().postDataJSON().policy;
        send(self, {
          body: {
            case: "playbackState",
            value: { channelId: "studio:studio-1", version: 2n, listenerDelayMs: 800, queuePolicy: policy },
          },
        });
        return route.fulfill({ status: 204 });
      }
      if (path.endsWith("/playback")) return route.fulfill({ json: playback() });
      if (path === "/api/me/studio/regulars") {
        if (method === "POST") {
          const body = route.request().postDataJSON() as { nickname?: string; userId?: string };
          if (body.nickname === "루나#1234") return route.fulfill({ status: 400, json: { code: "STU-021" } });
          if (body.nickname && body.nickname !== "솔#1111")
            return route.fulfill({ status: 404, json: { code: "STU-022" } });
          regulars.push({ userId: "guest", name: "솔", tag: "1111", addedAt: "2026-11-06T00:00:00Z" });
        }
        return route.fulfill({ json: { regulars, max: 50 } });
      }
      if (path.startsWith("/api/me/studio/regulars/")) {
        regulars = regulars.filter((r) => !path.endsWith(r.userId));
        return route.fulfill({ status: 204 });
      }
      if (path.endsWith("/door-photo")) {
        if (method === "PUT") {
          const bytes = route.request().postDataBuffer()!;
          uploads.push(bytes);
          expect(route.request().headers()["content-type"]).toBe("image/png");
          expect(bytes.readUInt32BE(16)).toBe(96);
          expect(bytes.readUInt32BE(20)).toBe(96);
          if (uploadDelay) await new Promise((resolve) => setTimeout(resolve, uploadDelay));
          photo = bytes;
          studio.doorPhotoVersion++;
          return route.fulfill({ json: { version: studio.doorPhotoVersion } });
        }
        if (method === "DELETE") {
          photo = null;
          studio.doorPhotoVersion = 0;
          return route.fulfill({ status: 204 });
        }
        return photo
          ? route.fulfill({ contentType: "image/png", body: photo })
          : route.fulfill({ status: 404 });
      }
      if (path.endsWith("/door-plate")) {
        studio.plateColor = route.request().postDataJSON().color;
        return route.fulfill({ json: studio });
      }
      if (path.endsWith("/door-intro")) {
        studio.doorIntro = route.request().postDataJSON().intro;
        return route.fulfill({ json: studio });
      }
      if (path === "/api/notices") return route.fulfill({ json: { notices: [], unread: false } });
      return route.fulfill({ status: 204 });
    });
    worlds.set(self, await fakeWorld(page, {
      snapshot: () => snapshot(self, !outside.has(self)),
      scope: () => (outside.has(self) ? { worldId: "loft", floorId: "2" } : { worldId: "loft", studioId: studio.id }),
      onClient: (message) => {
        const body = message.body;
        if (body.case === "kickFromStudio") {
          outside.add(body.value.userId);
          send(body.value.userId, {
            scope: { worldId: "loft" },
            body: {
              case: "studioExited",
              value: {
                studioId: studio.id,
                reason: StudioExitReason.KICKED,
                banUntilMs: body.value.banMinutes ? BigInt(Date.now() + body.value.banMinutes * 60000) : 0n,
                snapshot: snapshot(body.value.userId, false),
              },
            },
          });
          send(self, { body: { case: "kickResult", value: { userId: body.value.userId } } });
        }
      },
    }));
    await gotoWorld(page, { mapId: "studio" });
    await waitForPrompt(page, ko.world.map.computerPrompt);
    if (self === "me" || info) {
      await page.keyboard.press("e");
      await expect(page.getByRole("dialog")).toBeVisible();
    }
  }
  return {
    studio,
    setLocked: (locked: boolean) => {
      studio.locked = locked;
      send("me", {
        seq: ++roomSeq,
        scope: { worldId: "loft", studioId: studio.id },
        body: { case: "studioUpdated", value: { studio: room() } },
      });
    },
    uploads,
    start,
    send,
    delayUpload: (ms: number) => {
      uploadDelay = ms;
    },
    seedPhoto: (bytes: Buffer) => {
      photo = bytes;
      studio.doorPhotoVersion = 1;
    },
    setError: (next: typeof error) => {
      error = next;
    },
    setRegulars: (next: Regular[]) => {
      regulars = next;
    },
    emptyPeople: () => {
      guestListed = false;
      send("me", {
        scope: { worldId: "loft", studioId: studio.id },
        body: { case: "snapshot", value: snapshot("me") },
      });
    },
  };
}
async function originalPhoto(page: Page, size = 120) {
  return Buffer.from(
    await page.evaluate(async (size) => {
      const c = document.createElement("canvas");
      c.width = size;
      c.height = size === 20 ? 20 : 80;
      const ctx = c.getContext("2d")!;
      ctx.fillStyle = "#6e96e6";
      ctx.fillRect(0, 0, 120, 80);
      ctx.fillStyle = "#ffb454";
      ctx.fillRect(30, 20, 60, 60);
      const b = await new Promise<Blob>((resolve) => c.toBlob((v) => resolve(v!), "image/png"));
      return [...new Uint8Array(await b.arrayBuffer())];
    }, size),
  );
}
for (const size of [1920, 412]) {
  test(`owner photo upload crop plate intro and removal ${size}`, async ({ page }, info) => {
    // Long multi-step management flow (pre-M21 local budget, kept): 29–31 s here at 4 A725 cores (M21 A2, --cpus 10-13), near or over the 30 s default.
    test.setTimeout(120000);
    await page.setViewportSize({ width: size, height: size === 412 ? 915 : 1080 });
    const f = fixture();
    await f.start(page);
    await capture(page, info, "owner-basic", size);
    await page.getByRole("button", { name: ko.computer.giveBack }).scrollIntoViewIfNeeded();
    await capture(page, info, "owner-basic-bottom", size);
    f.setLocked(true);
    await expect(page.getByRole("button", { name: ko.computer.unlock })).toBeVisible();
    await page
      .getByLabel(ko.computer.renameLabel, { exact: true })
      .evaluate((el) => el.scrollIntoView({ block: "start" }));
    await capture(page, info, "owner-basic-locked", size);
    f.setLocked(false);
    await selectComputerTab(page, "door");
    await expect(page.getByText(k.photo.empty, { exact: true })).toBeVisible();
    await capture(page, info, "owner-photo-empty", size);
    const file = page.getByLabel(k.photo.pick, { exact: true });
    for (const [name, mimeType, buffer, key] of [
      ["test.gif", "image/gif", Buffer.from("x"), "type"],
      ["large.png", "image/png", Buffer.alloc(5242881), "size"],
    ] as const) {
      await file.setInputFiles({ name, mimeType, buffer });
      await expect(page.getByRole("alert")).toHaveText(k.photo.error[key]);
      await capture(page, info, `owner-photo-error-${key}`, size);
    }
    const bomb = Buffer.alloc(24);
    bomb.set([137, 80, 78, 71, 13, 10, 26, 10]);
    bomb.write("IHDR", 12);
    bomb.writeUInt32BE(8193, 16);
    bomb.writeUInt32BE(10, 20);
    await file.setInputFiles({ name: "bomb.png", mimeType: "image/png", buffer: bomb });
    await expect(page.getByRole("alert")).toHaveText(k.photo.error.dimensions);
    await capture(page, info, "owner-photo-error-dimensions", size);
    await file.setInputFiles({ name: "local.png", mimeType: "image/png", buffer: await originalPhoto(page) });
    await expect(page.getByRole("group", { name: k.photo.position })).toBeVisible();
    await capture(page, info, "owner-photo-crop", size);
    expect(f.uploads).toHaveLength(0);
    await page.getByRole("button", { name: k.photo.zoomIn, exact: true }).click();
    const crop = page.getByRole("group", { name: k.photo.position });
    await crop.focus();
    await page.keyboard.press("+");
    await page.keyboard.press("-");
    await page.keyboard.press("ArrowRight");
    const bounds = (await crop.boundingBox())!;
    await page.mouse.move(bounds.x + bounds.width / 2, bounds.y + bounds.height / 2);
    await page.mouse.down();
    await page.mouse.move(bounds.x + bounds.width / 2 - 25, bounds.y + bounds.height / 2, { steps: 4 });
    await page.mouse.up();
    expect(f.uploads).toHaveLength(0);
    await page.getByRole("button", { name: ko.computer.cancel, exact: true }).click();
    expect(f.uploads).toHaveLength(0);
    await expect(page.getByText(k.photo.empty, { exact: true })).toBeVisible();
    await file.setInputFiles({ name: "local.png", mimeType: "image/png", buffer: await originalPhoto(page) });
    await capture(page, info, "owner-photo-adjusting", size);
    await page.getByRole("button", { name: k.photo.upload, exact: true }).scrollIntoViewIfNeeded();
    await capture(page, info, "owner-photo-adjusting-actions", size);
    f.setError({ path: "door-photo", code: "COM-429", status: 429 });
    await page.getByRole("button", { name: k.photo.upload, exact: true }).click();
    await expect(page.getByRole("alert")).toHaveText(k.photo.error.rate);
    await capture(page, info, "owner-photo-error-rate", size);
    f.setError(null);
    f.delayUpload(1800);
    await page.getByRole("button", { name: k.photo.upload, exact: true }).click();
    await expect(page.getByRole("button", { name: k.photo.uploading })).toBeVisible();
    await capture(page, info, "owner-photo-uploading", size);
    await expect(page.getByAltText(k.photo.currentAlt)).toHaveJSProperty("naturalWidth", 96);
    await expect(page.getByAltText(k.photo.currentAlt)).toHaveCSS("image-rendering", "auto");
    expect(f.uploads).toHaveLength(1);
    await expect(page.getByText(k.photo.saved, { exact: true })).toBeVisible();
    await capture(page, info, "owner-photo-existing", size);
    await page.getByRole("button", { name: k.photo.delete, exact: true }).click();
    await expect(page.getByRole("button", { name: ko.computer.cancel })).toBeFocused();
    await capture(page, info, "owner-photo-delete", size);
    await page.getByRole("button", { name: ko.computer.cancel }).click();
    await page.getByRole("radio", { name: /하늘/u }).check();
    await page.getByRole("button", { name: k.plate.save }).click();
    await page
      .getByRole("heading", { name: k.plate.title, exact: true })
      .evaluate((el) => el.scrollIntoView({ block: "start" }));
    await capture(page, info, "owner-plate", size);
    await page.getByLabel(k.intro.label, { exact: true }).scrollIntoViewIfNeeded();
    await capture(page, info, "owner-intro-empty", size);
    await page.getByLabel(k.intro.label, { exact: true }).fill("밤에 함께 음악을 만들어요.");
    await page.getByRole("button", { name: k.intro.save }).click();
    await expect.poll(() => f.studio.doorIntro).toBe("밤에 함께 음악을 만들어요.");
    await capture(page, info, "owner-intro-filled", size);
    await page.getByRole("button", { name: k.photo.delete, exact: true }).click();
    await page
      .getByRole("dialog", { name: k.photo.deleteTitle })
      .getByRole("button", { name: k.photo.delete, exact: true })
      .click();
    await expect(page.getByText(k.photo.empty, { exact: true })).toBeVisible();
  });
  test(`owner current photo card ${size}`, async ({ page }, info) => {
    await page.setViewportSize({ width: size, height: size === 412 ? 915 : 1080 });
    const f = fixture();
    f.seedPhoto(await originalPhoto(page, 20));
    await f.start(page);
    await selectComputerTab(page, "door");
    await expect(page.getByAltText(k.photo.currentAlt)).toHaveJSProperty("naturalWidth", 20);
    await capture(page, info, "owner-photo-current", size);
  });
  test(`owner regulars add remove picker errors cap ${size}`, async ({ page }, info) => {
    await page.setViewportSize({ width: size, height: size === 412 ? 915 : 1080 });
    const f = fixture();
    await f.start(page);
    await selectComputerTab(page, "regulars");
    await expect(page.getByText(k.regulars.empty)).toBeVisible();
    await capture(page, info, "owner-regulars-empty", size);
    const input = page.getByLabel(k.regulars.label);
    const add = page.getByRole("button", { name: k.regulars.add, exact: true });
    for (const [name, key, scene] of [
      ["없음#1111", "notFound", "not-found"],
      ["루나#1234", "self", "self"],
    ] as const) {
      await input.fill(name);
      await add.click();
      await expect(page.getByRole("alert")).toHaveText(k.error[key]);
      await capture(page, info, `owner-regulars-error-${scene}`, size);
    }
    await page.getByRole("button", { name: k.regulars.inside }).click();
    await capture(page, info, "owner-regulars-picker", size);
    await page
      .getByRole("dialog", { name: k.regulars.inside })
      .getByRole("button", { name: k.regulars.add, exact: true })
      .click();
    await expect(page.getByText(k.regulars.added)).toBeVisible();
    await capture(page, info, "owner-regulars", size);
    await input.fill("솔#1111");
    await add.click();
    await expect(page.getByRole("alert")).toHaveText(k.error.already);
    await capture(page, info, "owner-regulars-error-already", size);
    await page.getByRole("button", { name: k.regulars.remove, exact: true }).click();
    await expect(page.getByText(k.regulars.removed)).toBeVisible();
    await capture(page, info, "owner-regulars-removed", size);
    await input.fill("솔#1111");
    await add.click();
    await expect(page.getByText(k.regulars.added)).toBeVisible();
    f.setRegulars(
      Array.from({ length: 50 }, (_, n) => ({
        userId: `regular-${n}`,
        name: `단골${n}`,
        tag: "2222",
        addedAt: "2026-11-06T00:00:00Z",
      })),
    );
    // M21 F13: the reload cold-boots the engine again — wait for the map (first-boot budget), then the prompt.
    await reloadWorld(page, { mapId: "studio" });
    await waitForPrompt(page, ko.world.map.computerPrompt);
    await page.keyboard.press("e");
    await selectComputerTab(page, "regulars");
    await expect(page.getByText(k.error.cap)).toBeVisible();
    await capture(page, info, "owner-regulars-error-cap", size);
    if (size === 412) {
      await page
        .getByRole("button", { name: k.regulars.remove, exact: true })
        .last()
        .scrollIntoViewIfNeeded();
      await capture(page, info, "owner-regulars-bottom", size);
    }
  });
  test(`owner kicks a second page and toggles queue policy ${size}`, async ({ page, context }, info) => {
    // Long multi-step management flow (pre-M21 local budget, kept): 30–34 s here at 4 A725 cores (M21 A2, --cpus 10-13), near or over the 30 s default.
    test.setTimeout(120000);
    await page.setViewportSize({ width: size, height: size === 412 ? 915 : 1080 });
    const f = fixture();
    const guest = await context.newPage();
    await guest.setViewportSize({ width: size, height: size === 412 ? 915 : 1080 });
    await f.start(guest, "guest");
    await f.start(page);
    await selectComputerTab(page, "queue");
    await expect(page.getByRole("radio", { name: k.queue.ANYONE })).toBeChecked();
    await capture(page, info, "owner-queue-anyone", size);
    await page.getByRole("radio", { name: k.queue.OWNER_AND_REGULARS }).click();
    await page.getByRole("button", { name: k.queue.save }).click();
    await expect(page.getByText(k.saved, { exact: true })).toBeVisible();
    await expect(page.getByRole("radio", { name: k.queue.OWNER_AND_REGULARS })).toBeChecked();
    await capture(page, info, "owner-queue-regulars", size);
    await selectComputerTab(page, "kick");
    await page.getByRole("radio", { name: "솔#1111" }).check();
    await capture(page, info, "owner-kick", size);
    await page.getByRole("button", { name: k.kick.continue }).click();
    await capture(page, info, "kick-confirm-immediate", size);
    await page.getByRole("button", { name: ko.computer.cancel }).click();
    await page.getByRole("combobox", { name: k.kick.when }).selectOption("30");
    await page.getByRole("button", { name: k.kick.continue }).click();
    await capture(page, info, "kick-confirm", size);
    await page
      .getByRole("dialog", { name: /내보낼까요/u })
      .getByRole("button", { name: k.kick.immediate, exact: true })
      .click();
    await expect(guest.getByText(k.notice.kicked, { exact: true })).toBeVisible();
    await capture(guest, info, "kicked-notice-30", size);
    // The next server notice is sent once the transient kicked notice (2.8 s) has expired, as observed on screen.
    await expect(guest.getByText(k.notice.kicked, { exact: true })).toBeHidden();
    f.send("guest", { body: { case: "error", value: { code: "STU-024", retryAfterMinutes: 23 } } });
    await expect(guest.getByText(k.notice.banned.replace("{{minutes}}", "23"))).toBeVisible();
    await capture(guest, info, "banned-entry", size);
    await expect(guest.getByText(k.notice.banned.replace("{{minutes}}", "23"))).toBeHidden();
    f.send("guest", {
      body: {
        case: "studioExited",
        value: {
          studioId: "studio-1",
          reason: StudioExitReason.KICKED,
          snapshot: {
            seq: 1n,
            selfUserId: "guest",
            floor: { floorId: "2", number: 2, mapId: "floor-template" },
            presences: [],
          },
        },
      },
    });
    await expect(guest.getByText(k.notice.kicked, { exact: true })).toBeVisible();
    await capture(guest, info, "kicked-notice", size);
    f.emptyPeople();
    await expect(page.getByText(k.kick.empty)).toBeVisible();
    await capture(page, info, "owner-kick-empty", size);
    await guest.close();
  });
  test(`studio information is read only ${size}`, async ({ page }, info) => {
    await page.setViewportSize({ width: size, height: size === 412 ? 915 : 1080 });
    const f = fixture();
    f.studio.doorIntro = "밤에 함께 음악을 만들어요.";
    f.studio.plateColor = "SKY";
    f.seedPhoto(await originalPhoto(page, 20));
    await f.start(page, "guest", true);
    await expect(page.getByText(f.studio.doorIntro, { exact: true })).toBeVisible();
    await expect(page.getByRole("textbox")).toHaveCount(0);
    await capture(page, info, "studio-info", size);
    await page.getByRole("heading", { name: /안에 있는 사람/u }).scrollIntoViewIfNeeded();
    await capture(page, info, "studio-info-bottom", size);
  });
}

test("large photo interaction work is bounded independently of original size", async ({ page }, info) => {
  test.setTimeout(120000);
  const f = fixture();
  await f.start(page);
  await selectComputerTab(page, "door");
  const timings = await page.evaluate(async () => {
    // Import the production paths: compare the former hot loop with the new per-move draw.
    const modulePath = "/src/features/studio-management/lib/browser-photo.ts";
    const { readLocalPhoto, renderPhoto, renderInteractivePhoto } = await import(/* @vite-ignore */ modulePath);
    const results = [];
    for (const size of [4096, 8192]) {
      const source = document.createElement("canvas");
      source.width = source.height = size;
      const ctx = source.getContext("2d")!;
      ctx.fillStyle = "#6e96e6";
      ctx.fillRect(0, 0, size, size);
      const blob = await new Promise<Blob>((resolve) => source.toBlob((value) => resolve(value!), "image/png"));
      source.width = source.height = 0;
      const photo = await readLocalPhoto(new File([blob], "large.png", { type: "image/png" }));
      const before = [], after = [];
      for (let n = 0; n < 5; n++) {
        let start = performance.now();
        renderPhoto(photo, 1.1, n / 10, 0).toDataURL("image/png");
        before.push(performance.now() - start);
        start = performance.now();
        renderInteractivePhoto(photo, 1.1, n / 10, 0).toDataURL("image/png");
        after.push(performance.now() - start);
      }
      results.push({ size, working: [photo.working.width, photo.working.height], before, after });
      photo.dispose();
    }
    return results;
  });
  for (const result of timings) {
    expect(result.working).toEqual([1024, 1024]);
    expect(Math.max(...result.after)).toBeLessThan(50);
    expect(result.after.reduce((a, b) => a + b, 0)).toBeLessThan(result.before.reduce((a, b) => a + b, 0) / 5);
  }
  await info.attach("large-photo-timings", { body: JSON.stringify(timings, null, 2), contentType: "application/json" });
  console.log("large-photo-timings", JSON.stringify(timings));
  expect(f.uploads).toHaveLength(0);
  // Exercise the actual editor too, ensuring it displays the bounded working image.
  await page.getByLabel(k.photo.pick, { exact: true }).setInputFiles({ name: "large.png", mimeType: "image/png", buffer: await originalPhoto(page, 4096) });
  const crop = page.getByRole("group", { name: k.photo.position });
  await expect(crop.locator("img")).toHaveJSProperty("naturalWidth", 1024);
  await crop.focus();
  await page.keyboard.press("+");
  await page.keyboard.press("ArrowRight");
  await expect(page.locator("#crop-position")).toHaveText(k.photo.positionValue.replace("{{x}}", "10").replace("{{y}}", "0"));
  expect(f.uploads).toHaveLength(0);
});
