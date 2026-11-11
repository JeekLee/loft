import { expect, test, type Page } from '@playwright/test';

import ko from '../../src/shared/lib/i18n/ko.json' with { type: 'json' };
import { selectComputerTab } from '../computer-navigation';
import { E2E_ADMIN_EMAIL } from './admin-email';
import { devLogin, fetchViewer } from './dev-login';
import { ApiSession, approveByName, revokeAllNamed, type Allocation } from './live-client';
import { closeOpened, leaveStudio, listener, track } from './playback-page';
import { clickDoor, clickMap, mapView, newPage, pageApi, recordWire, rideTo } from './world-page';

const prefix = 'E2E M19 L ';
const copy = ko.studioAnnouncement;
const flagOff = process.env.LOFT_FEATURES_STUDIO_NOTICES === 'false';
type Notice = { id: string; title: string; body: string; startDate: string; endDate: string | null; pinned: boolean; version: number; state: string };
const date = (days = 0) => new Date(Date.now() + 9 * 3600000 + days * 86400000).toISOString().slice(0, 10);
const input = (title: string, extra = {}) => ({ title, body: '', startDate: date(), endDate: date(2), pinned: false, ...extra });
async function read<T>(page: Page, path: string): Promise<T> {
  const response = await page.request.get(path);
  expect(response.ok(), `${path}: ${response.status()}`).toBe(true);
  return response.json();
}
async function allocate(page: Page, admin: ApiSession, name: string) {
  await pageApi(page, 'POST', '/api/studio-applications', { name, intro: '' });
  return approveByName(admin, name);
}
async function enter(page: Page, room: Allocation) {
  const { id } = await fetchViewer(page);
  if ((await page.locator('[data-shell-location]').getAttribute('aria-label')) !== `${room.floor}F`) await rideTo(page, room.floor);
  // Static door geometry appears before the first hydrated frame and camera follow.
  // Wait for our avatar and the allocated door before projecting a canvas click.
  await expect.poll(async () => {
    const view = await mapView(page);
    return view?.avatars.some(avatar => avatar.userId === id) === true
      && view.slots.some(slot => slot.slot === room.slot && slot.sprite === 'studio-door-occupied');
  }, { timeout: 15000, message: 'viewer and allocated door rendered before entry' }).toBe(true);
  await clickDoor(page, { slot: room.slot });
  await expect.poll(async () => (await mapView(page))?.mapId, { timeout: 15000 }).toBe('studio');
}
async function management(page: Page) {
  const { id } = await fetchViewer(page);
  await expect.poll(async () => (await mapView(page))?.avatars.some(avatar => avatar.userId === id) ?? false, { timeout: 15000 }).toBe(true);
  await clickMap(page, 126, 65);
  const dialog = page.getByRole('dialog', { name: ko.computer.manageTitle });
  await expect(dialog).toBeVisible();
  await selectComputerTab(dialog, 'announcements');
  return dialog;
}
async function writeUi(page: Page, title: string, body = '', pinned = false) {
  await page.getByRole('button', { name: copy.create, exact: true }).click();
  const form = page.getByRole('dialog', { name: copy.createTitle, exact: true });
  await form.getByLabel(copy.title, { exact: true }).fill(title);
  await form.getByLabel(copy.body, { exact: true }).fill(body);
  await form.getByLabel(copy.end, { exact: true }).fill(date(2));
  if (pinned) await form.getByRole('checkbox', { name: /맨 위에 고정/u }).check();
  const saved = page.waitForResponse(r => r.url().endsWith('/announcements') && r.request().method() === 'POST');
  await form.getByRole('button', { name: copy.post, exact: true }).click();
  const response = await saved;
  expect(response.status()).toBe(201);
  await expect(form).toHaveCount(0);
  return response.json() as Promise<Notice>;
}
const popup = (page: Page, name: string) => page.getByRole('dialog', { name: `${name} 공지`, exact: true });
const strip = (page: Page) => page.getByRole('button', { name: /^공지 ·/u });
async function closePopup(page: Page, name: string) {
  await popup(page, name).getByRole('button', { name: copy.visitorConfirm, exact: true }).click();
  await expect(popup(page, name)).toHaveCount(0);
}

test.use({ actionTimeout: 15000 });
test.afterEach(async () => { await closeOpened(); await revokeAllNamed(await ApiSession.admin(), prefix); });

test('owner UI, dismissal version, live strip, redesign and lifecycle', async ({ browser, baseURL }) => {
  test.skip(flagOff, 'flag-off server has its own acceptance case');
  test.setTimeout(180000);
  const admin = await ApiSession.admin(), run = Math.random().toString(36).slice(2, 7), name = `${prefix}${run}`;
  const { page: owner } = await listener(browser, baseURL, `주인${run}`, 'notice-owner');
  const { page: guest } = await listener(browser, baseURL, `손님${run}`, 'notice-guest');
  const room = await allocate(owner, admin, name);
  await enter(owner, room);
  const computer = await management(owner);
  const first = await writeUi(owner, '고정 공지', '', true);
  const second = await writeUi(owner, '두 줄 공지', '첫째 줄\n둘째 줄');
  await computer.getByRole('button', { name: ko.common.close, exact: true }).click();
  await leaveStudio(owner, 'floor-template');
  await enter(owner, room);
  await expect(strip(owner)).toContainText(first.title);
  await expect(popup(owner, name)).toHaveCount(0);
  await enter(guest, room);
  const dialog = popup(guest, name), articles = dialog.getByRole('article');
  await expect(articles).toHaveCount(2);
  await expect(articles.first()).toContainText(first.title);
  const body = dialog.getByText(second.body, { exact: true });
  await expect(body).toHaveText(second.body);
  await expect(body).toHaveCSS('white-space', 'pre-line');
  await articles.first().getByRole('checkbox', { name: copy.dismissWeek }).check();
  await closePopup(guest, name);
  await leaveStudio(guest, 'floor-template'); await enter(guest, room);
  await expect(dialog.getByRole('article')).toHaveCount(1);
  await expect(dialog).toContainText(second.title);
  await expect(dialog).not.toContainText(first.title);
  await closePopup(guest, name);
  const changed: Notice = await (await pageApi(owner, 'PUT', `/api/me/studio/announcements/${first.id}`, { ...first, title: '고친 고정 공지' })).json();
  expect(changed.version).toBeGreaterThan(first.version);
  await leaveStudio(guest, 'floor-template'); await enter(guest, room);
  await expect(dialog).toContainText(changed.title);
  await dialog.getByRole('article').filter({ hasText: changed.title }).getByRole('checkbox', { name: copy.dismissWeek }).check();
  await closePopup(guest, name);
  const third: Notice = await (await pageApi(owner, 'POST', '/api/me/studio/announcements', input('실시간 세 번째'))).json();
  await expect(strip(guest)).toContainText('외 2개', { timeout: 10000 });
  await expect(dialog).toHaveCount(0);
  await pageApi(owner, 'POST', `/api/me/studio/announcements/${third.id}/take-down`, { version: third.version });
  await expect(strip(guest)).toContainText('외 1개');
  await expect(dialog).toHaveCount(0);
  await strip(guest).click();
  await expect(dialog.getByRole('article')).toHaveCount(2);
  await expect(dialog).toContainText(changed.title);
  await closePopup(guest, name);
  await pageApi(owner, 'PUT', '/api/me/studio/design', { design: 'live' });
  await expect.poll(async () => (await mapView(guest))?.mapId).toBe('studio-live');
  await expect(dialog).toHaveCount(0);
  await pageApi(owner, 'POST', '/api/me/studio/return');
  expect(await admin.ok('GET', `/api/admin/studios/${room.studioId}/announcements`)).toEqual({ items: [], ended: [] });
  const ownerRead = await owner.request.get('/api/me/studio/announcements');
  expect(ownerRead.status()).toBe(403);
  expect(await ownerRead.json()).toMatchObject({ code: 'STU-012' });
  const next = await allocate(owner, admin, `${name} 재`);
  expect(next.studioId).not.toBe(room.studioId);
  expect(await read(owner, '/api/me/studio/announcements')).toEqual({ items: [], ended: [] });
});

test('socket reconnect resumes inside without reopening the entry popup', async ({ browser, baseURL }) => {
  test.skip(flagOff, 'flag-off server has its own acceptance case');
  test.setTimeout(90000);
  const admin = await ApiSession.admin(), run = Math.random().toString(36).slice(2, 7), name = `${prefix}${run}`;
  const { page: owner } = await listener(browser, baseURL, `접속${run}`, 'notice-reconnect-owner');
  const { page: guest } = await listener(browser, baseURL, `재접속${run}`, 'notice-reconnect-guest');
  await guest.addInitScript(() => {
    const Native = WebSocket;
    globalThis.WebSocket = class extends Native {
      constructor(url: string | URL, protocols?: string | string[]) {
        super(url, protocols);
        if (String(url).endsWith('/ws')) Object.assign(window, { __noticeSocket: this });
      }
    };
  });
  await guest.reload();
  const frames = recordWire(guest);
  const room = await allocate(owner, admin, name);
  const notice: Notice = await (await pageApi(owner, 'POST', '/api/me/studio/announcements', input('재접속 공지'))).json();
  await enter(guest, room);
  const dialog = popup(guest, name);
  await expect(dialog).toContainText(notice.title);
  await closePopup(guest, name);
  // Hold the guest offline so the write cannot arrive as a pre-disconnect StudioUpdated.
  await guest.context().setOffline(true);
  await guest.evaluate(async () => {
    const socket = (window as unknown as { __noticeSocket: WebSocket }).__noticeSocket;
    if (socket.readyState === WebSocket.CLOSED) return;
    await new Promise<void>(resolve => {
      socket.addEventListener('close', () => resolve(), { once: true });
      socket.close(4001, 'notice reconnect test');
    });
  });
  const title = '다시 연결한 뒤 바뀐 공지';
  const changed: Notice = await (await pageApi(owner, 'PUT', `/api/me/studio/announcements/${notice.id}`, { ...notice, title })).json();
  expect(changed.version).toBeGreaterThan(notice.version);

  // A deliberately held response makes a slow resume-as-entry regression observable.
  let releaseResponse!: () => void;
  const responseGate = new Promise<void>(resolve => { releaseResponse = resolve; });
  const path = `/api/studios/${room.studioId}/announcements`;
  await guest.route(`**${path}`, async route => {
    const response = await route.fetch();
    await responseGate;
    await route.fulfill({ response });
  });
  try {
    const from = frames.length;
    const refreshed = guest.waitForRequest(request => new URL(request.url()).pathname === path && request.method() === 'GET');
    await guest.context().setOffline(false);
    await expect.poll(() => frames.slice(from).some(f => f.body.case === 'snapshot' || f.body.case === 'studioEntered')).toBe(true);
    await refreshed;
    const liveStrip = guest.locator('[data-announcement-strip]');
    await expect(liveStrip).toContainText(notice.title);
    releaseResponse();
    // New content requires the resumed revision and asynchronous REST query to reach the app.
    await expect(liveStrip).toContainText(title);
    await expect(dialog).toHaveCount(0);
    const samples: { title: string; popups: number }[] = [];
    await expect.poll(async () => {
      samples.push(await guest.evaluate(() => ({
        title: document.querySelector('[data-announcement-strip]')?.textContent ?? '',
        popups: document.querySelectorAll('[data-announcement-popup]').length,
      })));
      return samples.length;
    }, { intervals: [50], timeout: 3000, message: 'updated strip stays settled without a late entry popup' }).toBe(10);
    expect(samples.every(sample => sample.title.includes(title))).toBe(true);
    expect(samples.map(sample => sample.popups)).toEqual(Array<number>(10).fill(0));
  } finally {
    releaseResponse();
    await guest.context().setOffline(false);
  }
});

test('scheduled KST boundary, concurrent eleventh form error and foreign PUT refusal', async ({ browser, baseURL }) => {
  test.skip(flagOff, 'flag-off server has its own acceptance case');
  test.setTimeout(120000);
  const admin = await ApiSession.admin(), run = Math.random().toString(36).slice(2, 7);
  const { page: owner } = await listener(browser, baseURL, `예약${run}`, 'notice-schedule');
  const { page: guest } = await listener(browser, baseURL, `방문${run}`, 'notice-schedule-guest');
  const room = await allocate(owner, admin, `${prefix}${run}`);
  const tomorrow = date(1);
  const scheduled: Notice = await (await pageApi(owner, 'POST', '/api/me/studio/announcements', input('내일 예약', { startDate: tomorrow }))).json();
  await enter(owner, room); const computer = await management(owner);
  await expect(computer.getByRole('listitem').filter({ hasText: scheduled.title })).toContainText(copy.scheduled);
  await enter(guest, room);
  const visitor = await read<{ items: Notice[]; nextChangeAt: string }>(guest, `/api/studios/${room.studioId}/announcements`);
  expect(visitor.items).toEqual([]);
  expect(Date.parse(visitor.nextChangeAt)).toBe(Date.parse(`${tomorrow}T00:00:00+09:00`));
  await expect(popup(guest, `${prefix}${run}`)).toHaveCount(0);
  // Open at nine; a real competing REST write fills slot ten before the form submits.
  for (let i = 0; i < 8; i++) await pageApi(owner, 'POST', '/api/me/studio/announcements', input(`한도 ${i}`));
  await computer.getByRole('button', { name: ko.common.close, exact: true }).click();
  await management(owner);
  await owner.getByRole('button', { name: copy.create, exact: true }).click();
  const form = owner.getByRole('dialog', { name: copy.createTitle, exact: true });
  await form.getByLabel(copy.title, { exact: true }).fill('열한 번째');
  await pageApi(owner, 'POST', '/api/me/studio/announcements', input('경쟁 열 번째'));
  const rejectedResponse = owner.waitForResponse(r => r.url().endsWith('/announcements') && r.request().method() === 'POST');
  await form.getByRole('button', { name: copy.post, exact: true }).click();
  const rejected = await rejectedResponse;
  expect(rejected.status()).toBe(409);
  expect(await rejected.json()).toMatchObject({ code: 'STU-033' });
  await expect(form.getByText(copy.errors['STU-033'])).toBeVisible();
  const xsrf = (await guest.context().cookies()).find(c => c.name === 'XSRF-TOKEN')!.value;
  const denied = await guest.request.put(`/api/me/studio/announcements/${scheduled.id}`, { data: { ...scheduled, title: '침입' }, headers: { 'X-XSRF-TOKEN': xsrf } });
  expect(denied.status()).toBe(403);
  expect((await read<{ items: Notice[] }>(owner, '/api/me/studio/announcements')).items.find(n => n.id === scheduled.id)?.title).toBe(scheduled.title);
});

test('admin public UI publication and allocated notice moderation link', async ({ browser, baseURL }) => {
  test.skip(flagOff, 'flag-off server has its own acceptance case');
  test.setTimeout(120000);
  const admin = await ApiSession.admin(), run = Math.random().toString(36).slice(2, 7);
  const page = track(await newPage(browser, baseURL));
  await devLogin(page, E2E_ADMIN_EMAIL); await page.goto('/admin');
  await page.getByRole('tab', { name: ko.admin.tabs.studioAnnouncements }).click();
  const publicRoom = (await admin.ok<{ studioId: string; name: string }[]>('GET', '/api/admin/studio-announcements')).find(s => s.studioId === 'public-2')!;
  await page.getByRole('button', { name: new RegExp(publicRoom.name, 'u') }).click();
  const notice = await writeUi(page, `공개 공지 ${run}`);
  try {
    const { page: guest } = await listener(browser, baseURL, `공개${run}`, 'notice-public');
    await clickDoor(guest, { target: 'public-studio:2' });
    await expect(popup(guest, publicRoom.name)).toContainText(notice.title);
    const { page: owner } = await listener(browser, baseURL, `분양${run}`, 'notice-moderated');
    const name = `${prefix}${run}`, room = await allocate(owner, admin, name);
    const allocated: Notice = await (await pageApi(owner, 'POST', '/api/me/studio/announcements', input('관리자가 내릴 공지'))).json();
    await page.getByRole('tab', { name: ko.admin.tabs.studios }).click();
    const row = page.getByRole('listitem').filter({ hasText: name });
    await row.getByRole('button', { name: '공지 1개', exact: true }).click();
    const moderation = popup(page, name);
    await expect(moderation).toContainText(allocated.title);
    await moderation.getByRole('button', { name: copy.takeDown, exact: true }).click();
    await page.getByRole('dialog', { name: copy.confirmTitle }).getByRole('button', { name: copy.confirm, exact: true }).click();
    await expect.poll(async () => (await admin.ok<{ items: Notice[] }>('GET', `/api/admin/studios/${room.studioId}/announcements`)).items.length).toBe(0);
    expect((await read<{ ended: Notice[] }>(owner, '/api/me/studio/announcements')).ended).toEqual(expect.arrayContaining([expect.objectContaining({ id: allocated.id, state: 'ENDED' })]));
  } finally { await admin.ok('POST', `/api/admin/studios/public-2/announcements/${notice.id}/take-down`, { version: notice.version }); }
});

test('flag off: announcement routes and visitor popup are absent', async ({ browser, baseURL }) => {
  test.skip(!flagOff, 'run with LOFT_FEATURES_STUDIO_NOTICES=false VITE_FEATURE_STUDIO_NOTICES=false');
  const admin = await ApiSession.admin();
  const { page } = await listener(browser, baseURL, '공지꺼짐', 'notice-off');
  expect((await admin.call('GET', '/api/admin/studio-announcements')).status).toBe(404);
  expect((await admin.call('GET', '/api/admin/studios/public-2/announcements')).status).toBe(404);
  expect((await admin.call('POST', '/api/admin/studios/public-2/announcements', input('꺼진 공지'))).status).toBe(404);
  expect((await page.request.get('/api/me/studio/announcements')).status()).toBe(404);
  await clickDoor(page, { target: 'public-studio:2' });
  await expect.poll(async () => (await mapView(page))?.mapId, { timeout: 15000 }).toBe('studio');
  expect((await page.request.get('/api/studios/public-2/announcements')).status()).toBe(404);
  await expect(page.locator('[data-announcement-popup]')).toHaveCount(0);
  await expect(strip(page)).toHaveCount(0);
});
