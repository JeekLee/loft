import { randomUUID } from 'node:crypto';
import { expect, test } from './support/diagnostics';
import { ApiSession, revokeAllNamed } from './live-client';
import { ko, person, PHONE } from './messages-page';
import { closeOpened } from './playback-page';
import { pageApi } from './world-page';
import { mapView } from '../support';
import { allocateGathering, createGatheringApi, gatheringForm, gatheringNow, PREFIX, resetGatherings, prepareGatherings, row } from './gathering-page';
import { doorE, openEasel } from './easel-page';

test.beforeEach(async () => { await prepareGatherings(await ApiSession.admin()); });
test.afterEach(async () => {
  await closeOpened();
  const admin = await ApiSession.admin();
  try { await revokeAllNamed(admin, PREFIX); } finally { await resetGatherings(admin); }
});
for (const phone of [false, true]) {
  test(`${phone ? 'phone 412 tap' : 'desktop E'}: easel intro, shared notices, live event, locked refusal and regular admission`, async ({ browser, baseURL }) => {
    const admin = await ApiSession.admin(), run = randomUUID().slice(0, 4);
    const a = await person(browser, baseURL, `이젤${run}`, 'easel-owner');
    const b = await person(browser, baseURL, `방문${run}`, 'easel-guest', phone ? PHONE : undefined);
    const name = `${PREFIX}${run}`, intro = '함께 음악을 만들어요';
    const room = await allocateGathering(a.page, admin, name);
    await pageApi(a.page, 'PUT', '/api/me/studio/door-intro', { intro });
    const today = new Date(Date.now() + 9 * 3_600_000).toISOString().slice(0, 10);
    const notice = await (await pageApi(a.page, 'POST', '/api/me/studio/announcements', { title: '문 밖에서도 같은 공지', body: '같이 들어요', startDate: today, endDate: null, pinned: true })).json();
    const { gathering: event } = await createGatheringApi(a.page, gatheringForm('지금 열리는 모임', await gatheringNow(a.page)));
    await pageApi(a.page, 'PUT', '/api/me/studio/lock', { password: '4321' });
    const dialog = await openEasel(b.page, room, name, phone);
    await expect(dialog).toContainText(intro);
    await expect(dialog).toContainText(ko.easel.footer);
    if (phone) {
      const bounds = await dialog.boundingBox();
      expect(bounds!.y + bounds!.height).toBeCloseTo(PHONE.height, 0);
      expect(bounds!.width).toBeLessThanOrEqual(PHONE.width);
    }
    await expect(dialog).toContainText(`작업실 소개 · 주인 ${a.handle}`);
    await expect(row(dialog, event.id)).toContainText(event.title);
    await dialog.getByRole('tab', { name: '공지', exact: true }).click();
    await expect(dialog).toContainText(notice.title);
    await dialog.getByRole('tab', { name: '이벤트', exact: true }).click();
    await row(dialog, event.id).getByRole('button', { name: ko.easel.enter, exact: true }).click();
    const password = b.page.getByRole('dialog', { name: new RegExp(name, 'u') }).filter({ has: b.page.getByLabel(ko.world.studio.password.label) });
    await expect(password).toBeVisible();
    await password.getByLabel(ko.world.studio.password.label).fill('wrong');
    await password.getByRole('button', { name: ko.world.studio.password.submit, exact: true }).click();
    await expect(password.getByRole('alert')).toHaveText(ko.world.studio.error.wrongPassword);
    expect((await mapView(b.page))?.mapId).toBe('floor-template');
    await b.page.keyboard.press('Escape');
    await pageApi(a.page, 'POST', '/api/me/studio/regulars', { userId: b.id });
    await row(dialog, event.id).getByRole('button', { name: ko.easel.enter, exact: true }).click();
    await expect.poll(async () => (await mapView(b.page))?.mapId).toBe('studio');
    const insidePopup = b.page.getByRole('dialog', { name: `${name} 공지`, exact: true });
    await expect(insidePopup).toContainText(notice.title);
    await insidePopup.getByRole('button', { name: ko.studioAnnouncement.visitorConfirm, exact: true }).click();
    await expect(insidePopup).toHaveCount(0);
    const inside = await b.page.request.get(`/api/studios/${room.studioId}/announcements`);
    expect(inside.status()).toBe(200);
    expect((await inside.json()).items.map((n: { id: string }) => n.id)).toEqual([notice.id]);
    // Leave and use the door's own E: the adjacent easel must not steal this interaction.
    const { clickDoor } = await import('./world-page');
    await clickDoor(b.page, { target: 'exit' });
    await expect.poll(async () => (await mapView(b.page))?.mapId).toBe('floor-template');
    await doorE(b.page, room);
    expect(b.navigations()).toBe(0);
  });
}
