import { randomUUID } from 'node:crypto';
import type { Browser } from '@playwright/test';
import { expect, test } from './support/diagnostics';
import { ApiSession, approveByName, revokeAllNamed } from './live-client';
import { ko, person, PHONE } from './messages-page';
import { closeOpened } from './playback-page';
import { rideTo } from './world-page';
import { mapView } from '../support';
import { gatheringForm, PREFIX, resetGatherings, prepareGatherings, row } from './gathering-page';
import { doorE, openEasel } from './easel-page';

test.beforeEach(async () => { await prepareGatherings(await ApiSession.admin()); });
test.afterEach(async () => {
  await closeOpened();
  const admin = await ApiSession.admin();
  try { await revokeAllNamed(admin, PREFIX); } finally { await resetGatherings(admin); }
});

/** Owner setup needs real HTTP credentials, not an extra browser/voice connection. */
async function fixture(browser: Browser, baseURL: string | undefined, phone: boolean) {
  const admin = await ApiSession.admin(), run = randomUUID().slice(0, 4);
  const owner = await ApiSession.onboarded(`이젤${run}`, 'easel-owner');
  const viewer = await owner.ok<{ nickname: { display: string } }>('GET', '/api/me');
  const name = `${PREFIX}${run}`;
  await owner.ok('POST', '/api/studio-applications', { name, intro: '' });
  const room = await approveByName(admin, name);
  const guest = await person(browser, baseURL, `방문${run}`, 'easel-guest', phone ? PHONE : undefined);
  return { owner, handle: viewer.nickname.display, name, room, guest };
}
async function liveEvent(owner: ApiSession) {
  const { serverNow } = await owner.ok<{ serverNow: string }>('GET', '/api/me/studio/gatherings');
  return owner.ok<{ gathering: { id: string; title: string } }>('POST', '/api/me/studio/gatherings', gatheringForm('지금 열리는 모임', Date.parse(serverNow)));
}

for (const phone of [false, true]) {
  const label = phone ? 'phone 412 tap' : 'desktop E';
  test(`${label}: easel content, same active notice inside, and normal live entry`, async ({ browser, baseURL }) => {
    const { owner, handle, name, room, guest: b } = await fixture(browser, baseURL, phone);
    const intro = '함께 음악을 만들어요';
    await owner.ok('PUT', '/api/me/studio/door-intro', { intro });
    const today = new Date(Date.now() + 9 * 3_600_000).toISOString().slice(0, 10);
    const notice = await owner.ok<{ id: string; title: string }>('POST', '/api/me/studio/announcements', { title: '문 밖에서도 같은 공지', body: '같이 들어요', startDate: today, endDate: null, pinned: true });
    const { gathering: event } = await liveEvent(owner);
    const dialog = await openEasel(b.page, room, name, phone);
    await expect(dialog).toContainText(intro);
    await expect(dialog).toContainText(ko.easel.footer);
    await expect(dialog).toContainText(`작업실 소개 · 주인 ${handle}`);
    if (phone) {
      const bounds = await dialog.boundingBox();
      expect(bounds!.y + bounds!.height).toBeCloseTo(PHONE.height, 0);
      expect(bounds!.width).toBeLessThanOrEqual(PHONE.width);
    }
    await expect(row(dialog, event.id)).toContainText(event.title);
    await dialog.getByRole('tab', { name: '공지', exact: true }).click();
    await expect(dialog).toContainText(notice.title);
    await dialog.getByRole('tab', { name: '이벤트', exact: true }).click();
    await row(dialog, event.id).getByRole('button', { name: ko.easel.enter, exact: true }).click();
    await expect.poll(async () => (await mapView(b.page))?.mapId).toBe('studio');
    const popup = b.page.getByRole('dialog', { name: `${name} 공지`, exact: true });
    await expect(popup).toContainText(notice.title);
    await popup.getByRole('button', { name: ko.studioAnnouncement.visitorConfirm, exact: true }).click();
    await expect(popup).toHaveCount(0);
    const inside = await b.page.request.get(`/api/studios/${room.studioId}/announcements`);
    expect(inside.status()).toBe(200);
    expect((await inside.json()).items.map((n: { id: string }) => n.id)).toEqual([notice.id]);
    expect(b.navigations()).toBe(0);
  });

  test(`${label}: locked live entry refuses a visitor and admits a newly added regular`, async ({ browser, baseURL }) => {
    const { owner, name, room, guest: b } = await fixture(browser, baseURL, phone);
    const { gathering: event } = await liveEvent(owner);
    await owner.ok('PUT', '/api/me/studio/lock', { password: '4321' });
    const dialog = await openEasel(b.page, room, name, phone);
    await row(dialog, event.id).getByRole('button', { name: ko.easel.enter, exact: true }).click();
    const password = b.page.getByRole('dialog', { name: new RegExp(name, 'u') }).filter({ has: b.page.getByLabel(ko.world.studio.password.label) });
    await expect(password).toBeVisible();
    await password.getByLabel(ko.world.studio.password.label).fill('wrong');
    await password.getByRole('button', { name: ko.world.studio.password.submit, exact: true }).click();
    await expect(password.getByRole('alert')).toHaveText(ko.world.studio.error.wrongPassword);
    expect((await mapView(b.page))?.mapId).toBe('floor-template');
    await b.page.keyboard.press('Escape');
    await owner.ok('POST', '/api/me/studio/regulars', { userId: b.id });
    await row(dialog, event.id).getByRole('button', { name: ko.easel.enter, exact: true }).click();
    await expect.poll(async () => (await mapView(b.page))?.mapId).toBe('studio');
    expect(b.navigations()).toBe(0);
  });

  test(`${label}: the door keeps its own E and has no legacy introduction bubble`, async ({ browser, baseURL }) => {
    const { owner, room, guest: b } = await fixture(browser, baseURL, phone);
    await owner.ok('PUT', '/api/me/studio/door-intro', { intro: '문 앞 소개는 게시판에서 봐요' });
    await rideTo(b.page, room.floor);
    await doorE(b.page, room);
    expect(b.navigations()).toBe(0);
  });
}
