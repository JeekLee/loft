import { readFile } from 'node:fs/promises';
import { StudioKind, StudioSlotState } from '@loft/protocol';
import { expect, test, type Page } from './hermetic-fixtures';
import { fakeWorld, gotoWorld, mapView, waitForCameraSettled, waitForMap, waitForPrompt, walkTo } from './support';
import { studioEventsOff } from './support/studio-events-flag';
import avatar from '../public/assets/art/avatar/avatar-manifest.json' with { type: 'json' };
import ko from '../src/shared/lib/i18n/ko.json' with { type: 'json' };

test.use({ hasTouch: true });
async function setup(page: Page, width: number, { intro = true, locked = false, off = false, atDoor = false, photoVersion = 1 } = {}) {
  if (off) await studioEventsOff(page);
  await page.setViewportSize({ width, height: width === 412 ? 915 : 1080 });
  const unexpected: string[] = [];
  const photo = await readFile(new URL('./fixtures/door-photo.png', import.meta.url));
  const announcement = { id: 'notice', title: '문 앞에서도 보는 공지', body: '늦게 와도 괜찮아요.', startDate: '2026-11-19', endDate: null, pinned: true, state: 'ACTIVE', version: 0, endedAt: null };
  const data = { studioId: 'room', name: '비밀 작업실', floor: 2, slot: 1, intro: intro ? '새벽까지 천천히, 같이 곡을 만들어요.' : null, owner: { userId: 'owner', displayName: '루나', tag: '1234' }, photoVersion, announcements: [announcement], nextChangeAt: null };
  let reads = 0;
  await page.route('**/api/**', async route => {
    const path = new URL(route.request().url()).pathname;
    let json: unknown;
    if (path === '/api/me') json = { id: 'me', email: 'reader@example.com', role: 'USER', onboarding: 'COMPLETE', nickname: { name: '하늘', tag: '0001', display: '하늘#0001' }, avatar: avatar.default };
    else if (path === '/api/me/studio') json = { studio: null, application: null };
    else if (path === '/api/me/blocks') json = [];
    else if (path === '/api/voice/token') return route.fulfill({ status: 404, json: { code: 'COM-404' } });
    else if (path === '/api/studios/room/door-photo') return route.fulfill({ contentType: 'image/png', body: photo });
    else if (path === '/api/studios/room/easel') { reads++; json = { ...data, serverNow: new Date().toISOString() }; }
    else if (path === '/api/studios/room/gatherings') {
      const now = Date.now();
      json = { items: [{ id: 'live', title: '새벽 어쿠스틱 라이브', description: '직접 만든 곡 6곡을 불러요.', kind: 'PERFORMANCE', state: 'LIVE', startsAt: new Date(now - 60000).toISOString(), endsAt: new Date(now + 3600000).toISOString(), scheduledEndsAt: new Date(now + 3600000).toISOString(), version: 0, cancelReason: null, ownerIsFriend: false, venue: { kind: 'STUDIO', studioId: 'room', studioKind: 'ALLOCATED', floor: 2, slot: 1, name: '비밀 작업실' } }], serverNow: new Date(now).toISOString(), nextChangeAt: null };
    } else if (path === '/api/studios/room/announcements') json = { revision: 0, items: [], nextChangeAt: null };
    else if (path === '/api/studios/room/playlist') json = { studioId: 'room', items: [], max: 50, nowPlayingItemId: null };
    else if (path === '/api/studios/room/playback') json = { channelId: 'studio:room', version: 1, nowPlaying: null, upcoming: [], listenerDelayMs: 800 };
    else if (path === '/api/studios/room') json = { id: 'room', kind: 'ALLOCATED', name: '비밀 작업실', floorNumber: 2, slot: 1, owner: { name: '루나', tag: '1234' }, locked, viewerIsRegular: false, plateColor: null, doorIntro: data.intro ?? '', doorPhotoVersion: photoVersion };
    else return route.fallback();
    return route.fulfill({ json });
  });
  // A request which reaches the closed backend is always a missing fixture, never silently ignored.
  page.on('response', response => { if (response.url().includes('/api/') && response.status() >= 500) unexpected.push(response.url()); });
  const room = { studioId: 'room', name: '비밀 작업실', ownerUserId: 'owner', locked, kind: StudioKind.ALLOCATED, floorId: '2', slot: 1 };
  const person = { userId: 'me', displayName: '하늘', tag: '0001', appearance: avatar.default, x: atDoor ? 160 : 144, y: off || atDoor ? 112 : 144 };
  const corridor = { seq: 1n, selfUserId: 'me', floor: { floorId: '2', number: 2, mapId: 'floor-template' }, presences: [person], slots: [{ slot: 1, studioId: 'room', name: room.name, state: locked ? StudioSlotState.LOCKED : StudioSlotState.OCCUPIED, intro: data.intro ?? '', photoVersion: BigInt(photoVersion) }, { slot: 2, state: StudioSlotState.EMPTY }, { slot: 3, state: StudioSlotState.EMPTY }, { slot: 4, state: StudioSlotState.EMPTY }] };
  let inside = false;
  const inRoom = () => ({ ...corridor, studio: room, floor: { ...corridor.floor, mapId: 'studio' }, presences: [{ ...person, x: 208, y: 112 }], slots: [] });
  const world = await fakeWorld(page, { snapshot: () => inside ? inRoom() : corridor,
    scope: () => inside ? { worldId: 'loft', studioId: 'room' } : { worldId: 'loft', floorId: '2' },
    onClient: (message, socket) => {
      if (message.body.case !== 'enterStudio') return;
      if (locked) { socket.send({ body: { case: 'error', value: { code: message.body.value.password ? 'STU-003' : 'STU-002', message: 'locked' } } }); return; }
      inside = true;
      socket.send({ scope: { worldId: 'loft', studioId: 'room' }, body: { case: 'studioEntered', value: { studio: room, snapshot: inRoom() } } });
    },
  });
  await gotoWorld(page, { mapId: 'floor-template' });
  return { world, unexpected, reads: () => reads, data };
}
async function open(page: Page, width: number) {
  await walkTo(page, { x: 176, y: 112 });
  await waitForPrompt(page, ko.world.map.boardPrompt);
  if (width === 412) {
    const p = await page.evaluate(() => (window as unknown as { __LOFT_E2E__: { mapToClient(x: number, y: number): { x: number; y: number } } }).__LOFT_E2E__.mapToClient(176, 80));
    await page.touchscreen.tap(p.x, p.y);
  } else await page.keyboard.press('e');
  const dialog = page.getByRole('dialog', { name: '비밀 작업실', exact: true });
  await expect(dialog).toBeVisible();
  await expect(dialog.getByText('새벽 어쿠스틱 라이브', { exact: true })).toBeVisible();
  return dialog;
}
for (const width of [1920, 412]) {
  test(`${width}px door E wins at the real door/easel midpoint`, async ({ page }) => {
    const state = await setup(page, width, { atDoor: true });
    await waitForPrompt(page, ko.world.map.openPrompt);
    expect((await mapView(page))?.doorIntro).toBeNull();
    await page.keyboard.press('e');
    await waitForMap(page, 'studio');
    expect(state.world.cases()).toContain('enterStudio');
    expect(state.reads()).toBe(0);
    expect(state.unexpected).toEqual([]);
  });
  test(`${width}px walk, prompt, open, tabs and normal live entry`, async ({ page }) => {
    const state = await setup(page, width);
    await expect.poll(async () => (await mapView(page))?.easels.length).toBe(4);
    expect((await mapView(page))?.doorIntro).toBeNull();
    if (width === 1920) { await page.getByRole('button', { name: ko.shell.panelClose, exact: true }).click(); await waitForCameraSettled(page); }
    if (process.env.LOFT_EASEL_EVIDENCE) await page.screenshot({ path: `${process.env.LOFT_EASEL_EVIDENCE}/①-corridor-${width}.png` });
    const dialog = await open(page, width);
    await expect(dialog.getByText(state.data.intro!)).toBeVisible();
    await expect(dialog.getByRole('button', { name: '문 사진 신고' })).toBeVisible();
    await expect(dialog.getByRole('button', { name: ko.easel.report })).toBeInViewport();
    const photo = dialog.getByRole('img', { name: ko.report.photoPreview });
    await expect(photo).toBeVisible();
    await expect(photo).toHaveAttribute('src', '/api/studios/room/door-photo?v=1');
    await expect.poll(() => photo.evaluate(el => (el as HTMLImageElement).naturalWidth)).toBeGreaterThan(0);
    await expect(dialog.getByText(ko.easel.footer)).toBeVisible();
    if (width === 412) {
      const bounds = await dialog.boundingBox();
      expect(bounds!.y + bounds!.height).toBeCloseTo(915, 0);
      for (const button of await dialog.getByRole('button').all()) expect((await button.boundingBox())!.height).toBeGreaterThanOrEqual(44);
    }
    if (process.env.LOFT_EASEL_EVIDENCE) await page.screenshot({ path: `${process.env.LOFT_EASEL_EVIDENCE}/④-intro-${width}.png` });
    await dialog.getByRole('tab', { name: '공지', exact: true }).click();
    await expect(dialog.getByText('문 앞에서도 보는 공지')).toBeVisible();
    await dialog.getByRole('tab', { name: '이벤트', exact: true }).click();
    await dialog.getByRole('button', { name: ko.easel.enter }).click();
    await waitForMap(page, 'studio');
    await expect(dialog).toHaveCount(0);
    expect(state.world.cases()).toContain('enterStudio');
    expect(state.world.cases()).not.toContain('visitGatheringStudio');
    expect(state.unexpected).toEqual([]);
  });
  test(`${width}px open notices update on edit and takedown hints without occupancy refetches`, async ({ page }) => {
    const state = await setup(page, width);
    const dialog = await open(page, width);
    await dialog.getByRole('tab', { name: '공지', exact: true }).click();
    await expect(dialog.getByText('문 앞에서도 보는 공지')).toBeVisible();
    const reads = state.reads();
    state.data.announcements[0] = { ...state.data.announcements[0]!, title: '무기한 공지 수정', body: '바뀐 내용' };
    state.world.send({ body: { case: 'studioAnnouncementsChanged', value: { studioIds: ['room', 'another-room'] } } });
    await expect(dialog.getByText('무기한 공지 수정')).toBeVisible();
    await expect(dialog.getByText('바뀐 내용')).toBeVisible();
    expect(state.reads()).toBe(reads + 1);
    const beforeSlot = state.reads();
    state.world.send({ seq: 2n, scope: { worldId: 'loft', floorId: '2' }, body: { case: 'studioSlotUpdated', value: { slot: { slot: 1, studioId: 'room', name: state.data.name, state: StudioSlotState.OCCUPIED, online: 2, intro: state.data.intro!, photoVersion: 1n } } } });
    await expect.poll(() => page.evaluate(() => (window as unknown as { __LOFT_E2E__: { worldState(): { seq: number } } }).__LOFT_E2E__.worldState().seq)).toBe(2);
    expect(state.reads()).toBe(beforeSlot);
    // The changed slot has been applied; a hint for another studio must not refresh this easel.
    state.world.send({ body: { case: 'studioAnnouncementsChanged', value: { studioIds: ['other-room'] } } });
    state.data.announcements = [];
    state.world.send({ body: { case: 'studioAnnouncementsChanged', value: { studioIds: ['room', 'another-room'] } } });
    await expect(dialog.getByText('공지가 없어요')).toBeVisible();
    expect(state.reads()).toBe(beforeSlot + 1);
    expect(state.unexpected).toEqual([]);
  });
  test(`${width}px no intro retains photo report and locked entry uses the existing refusal`, async ({ page }) => {
    const state = await setup(page, width, { intro: false, locked: true });
    const dialog = await open(page, width);
    await expect(dialog.getByText(/작업실 소개 · 주인/)).toHaveCount(0);
    await expect(dialog.getByRole('button', { name: ko.easel.report })).toBeVisible();
    await expect(dialog.getByRole('button', { name: ko.easel.report })).toBeInViewport();
    const photo = dialog.getByRole('img', { name: ko.report.photoPreview });
    await expect(photo).toBeVisible();
    await expect.poll(() => photo.evaluate(el => (el as HTMLImageElement).naturalWidth)).toBeGreaterThan(0);
    if (process.env.LOFT_EASEL_EVIDENCE) await page.screenshot({ path: `${process.env.LOFT_EASEL_EVIDENCE}/④-no-intro-${width}.png` });
    await dialog.getByRole('button', { name: ko.easel.report }).click();
    const report = page.getByRole('dialog', { name: ko.report.photoTitle });
    await expect(report).toBeVisible();
    await page.keyboard.press('Escape');
    await expect(report).toHaveCount(0);
    await dialog.getByRole('button', { name: ko.easel.enter }).click();
    const password = page.getByRole('dialog', { name: ko.world.studio.password.title.replace('{{name}}', '비밀 작업실') });
    await expect(password).toBeVisible();
    await password.getByLabel(ko.world.studio.password.label).fill('wrong');
    await password.getByRole('button', { name: ko.world.studio.password.submit, exact: true }).click();
    await expect(password.getByRole('alert')).toHaveText(ko.world.studio.error.wrongPassword);
    expect(state.unexpected).toEqual([]);
  });
  test(`${width}px no photo omits the preview and report action`, async ({ page }) => {
    const state = await setup(page, width, { photoVersion: 0 });
    const dialog = await open(page, width);
    await expect(dialog.getByText(state.data.intro!)).toBeVisible();
    await expect(dialog.getByRole('img', { name: ko.report.photoPreview })).toHaveCount(0);
    await expect(dialog.getByRole('button', { name: ko.easel.report })).toHaveCount(0);
    if (process.env.LOFT_EASEL_EVIDENCE) await page.screenshot({ path: `${process.env.LOFT_EASEL_EVIDENCE}/④-no-photo-${width}.png` });
    expect(state.unexpected).toEqual([]);
  });
  test(`${width}px flag off keeps the old bubble with no easels`, async ({ page }) => {
    const state = await setup(page, width, { off: true });
    await waitForPrompt(page, ko.world.map.openPrompt);
    await expect.poll(async () => (await mapView(page))?.doorIntro?.fullText).toBe(state.data.intro);
    expect((await mapView(page))?.easels).toEqual([]);
    await expect(page.getByRole('button', { name: ko.world.map.reportDoorPhoto })).toBeVisible();
    await page.keyboard.press('e'); await waitForMap(page, 'studio');
    expect(state.reads()).toBe(0); expect(state.unexpected).toEqual([]);
  });
}
