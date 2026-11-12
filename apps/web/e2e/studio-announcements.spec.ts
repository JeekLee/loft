import { create, toBinary, fromBinary, ServerMessageSchema, ClientMessageSchema, StudioKind } from '@loft/protocol';
import { expect, test } from './hermetic-fixtures';
import { answerPing } from './pong';
import avatar from '../public/assets/art/avatar/avatar-manifest.json' with { type: 'json' };
import ko from '../src/shared/lib/i18n/ko.json' with { type: 'json' };

for (const width of [1920, 412]) test(`entry notices, dismiss one, re-entry and panel all ${width}`, async ({ page }, info) => {
  await page.setViewportSize({ width, height: width === 412 ? 915 : 1080 });
  const room = { studioId: 'public-1', name: '루나의 밤 작업실', kind: StudioKind.PUBLIC, floorId: '1', announcementsRevision: 1n };
  const items = [
    { id: 'live', version: 1, title: '오늘 밤 9시 라이브', body: '새로 만든 곡 세 곡 처음 들려드려요.\n늦게 오셔도 정말 정말 정말 정말 정말 정말 정말 괜찮아요!\nhttps://example.com/' + 'a'.repeat(150), startDate: '2026-11-11', endDate: '2026-11-12', pinned: true, state: 'ACTIVE', endedAt: null },
    { id: 'lofi', version: 1, title: '이번 주는 로파이 위주로 틀어요', body: '작업하면서 듣기 좋은 곡 위주예요. 추천 곡은 큐에 넣어 주세요.', startDate: '2026-11-10', endDate: '2026-11-16', pinned: false, state: 'ACTIVE', endedAt: null },
  ];
  await page.route('**/api/me', route => route.fulfill({ json: { id: 'me', email: 'luna@example.com', role: 'USER', onboarding: 'COMPLETE', nickname: { name: '루나', tag: '1234', display: '루나#1234' }, avatar: avatar.default } }));
  await page.route('**/api/me/studio', route => route.fulfill({ json: { studio: null, application: null, notices: [] } }));
  await page.route('**/api/voice/token', route => route.fulfill({ status: 404, json: { code: 'VOC-001' } }));
  await page.route('**/api/studios/*/announcements', route => route.fulfill({ json: { revision: 1, items, nextChangeAt: null } }));
  await page.route('**/api/studios/*/playback', route => route.fulfill({ json: { channelId: 'studio:public-1', version: 1, nowPlaying: null, upcoming: [], listenerDelayMs: 800 } }));
  await page.route('**/api/studios/*/playlist', route => route.fulfill({ json: { studioId: 'public-1', items: [], max: 50, nowPlayingItemId: null } }));
  await page.route('**/api/hall/playback', route => route.fulfill({ json: { channelId: 'hall', version: 1, nowPlaying: null, upcoming: [], listenerDelayMs: 800 } }));
  let enter!: () => void;
  let exit!: () => void;
  await page.routeWebSocket(/\/ws$/, ws => {
    const presence = { userId: 'me', displayName: '루나', tag: '1234', appearance: avatar.default, x: 208, y: 112, facing: 1 };
    const send = (input: Parameters<typeof create<typeof ServerMessageSchema>>[1]) => ws.send(Buffer.from(toBinary(ServerMessageSchema, create(ServerMessageSchema, input))));
    const hall = { selfUserId: 'me', seq: 1n, floor: { floorId: '1', number: 1, mapId: 'hall-1f' }, presences: [{ ...presence, x: 112, y: 112 }] };
    enter = () => send({ scope: { worldId: 'loft', studioId: room.studioId }, body: { case: 'studioEntered', value: { studio: room, snapshot: { ...hall, studio: room, floor: { ...hall.floor, mapId: 'studio' }, presences: [presence] } } } });
    exit = () => send({ scope: { worldId: 'loft', floorId: '1' }, body: { case: 'studioExited', value: { snapshot: hall } } });
    ws.onMessage(data => {
      if (typeof data === 'string' || answerPing(ws, data)) return;
      const body = fromBinary(ClientMessageSchema, new Uint8Array(data)).body;
      if (body.case === 'enterStudio') enter();
      if (body.case === 'joinWorld') send({ scope: { worldId: 'loft', floorId: '1' }, body: { case: 'snapshot', value: hall } });
    });
  });
  await page.goto('/');
  await expect.poll(() => !!enter).toBe(true);
  await expect(page.locator('[data-shell-panel]')).toBeAttached();
  await expect.poll(() => page.evaluate(() => (globalThis as { __LOFT_E2E__?: { mapView?(): { mapId: string } } }).__LOFT_E2E__?.mapView?.().mapId)).toBe('hall-1f');
  await page.keyboard.press('e');
  const dialog = page.getByRole('dialog', { name: '루나의 밤 작업실 공지' });
  await expect(dialog).toBeVisible();
  await expect(dialog.getByRole('article')).toHaveCount(2);
  if (width === 412) {
    const title = dialog.locator('article h3').first();
    expect(await title.evaluate(el => getComputedStyle(el).wordBreak)).toBe('keep-all');
    expect(await title.evaluate(el => getComputedStyle(el).overflowWrap)).toBe('anywhere');
    const prose = dialog.locator('article > p').first();
    expect(await prose.evaluate(el => getComputedStyle(el).wordBreak)).toBe('keep-all');
    expect(await prose.evaluate(el => {
      const node = el.firstChild!;
      const start = node.textContent!.indexOf('괜찮아요!');
      const range = document.createRange();
      range.setStart(node, start); range.setEnd(node, start + 5);
      return range.getClientRects().length;
    })).toBe(1);
    expect(await prose.evaluate(el => el.scrollWidth <= el.clientWidth)).toBe(true);
  }
  await expect.poll(() => page.evaluate(() => (globalThis as { __LOFT_E2E__?: { mapView?(): { mapId: string } } }).__LOFT_E2E__?.mapView?.().mapId)).toBe('studio');
  const evidence = (name: string) => process.env.LOFT_W2_EVIDENCE_DIR ? `${process.env.LOFT_W2_EVIDENCE_DIR}/${name}-${width}.png` : info.outputPath(`${name}-${width}.png`);
  await page.screenshot({ path: evidence('entry-popup') });
  await dialog.getByRole('checkbox').first().check();
  await page.screenshot({ path: evidence('dismiss-ticked') });
  // Focus remains inside the dialog in either direction.
  await dialog.getByRole('button', { name: ko.studioAnnouncement.visitorConfirm }).focus();
  await page.keyboard.press('Tab');
  await expect(dialog.getByRole('button', { name: ko.common.close })).toBeFocused();
  await dialog.getByRole('button', { name: ko.studioAnnouncement.visitorConfirm }).click();
  await expect(dialog).toHaveCount(0);
  // A server resume reply has no client entry request and must not reopen the popup.
  items[0]!.title = '다시 연결한 뒤 갱신된 공지';
  room.announcementsRevision = 2n;
  enter();
  await expect(page.locator('[data-announcement-strip]')).toContainText(items[0]!.title);
  await expect(dialog).toHaveCount(0);
  exit();
  await expect(page.locator('[data-announcement-strip]')).toHaveCount(0);
  await expect.poll(() => page.evaluate(() => (globalThis as { __LOFT_E2E__?: { mapView?(): { mapId: string } } }).__LOFT_E2E__?.mapView?.().mapId)).toBe('hall-1f');
  await page.keyboard.press('e');
  await expect(dialog).toBeVisible();
  await expect(dialog.getByRole('article')).toHaveCount(1);
  await expect(dialog.getByText(items[1]!.title)).toBeVisible();
  await page.screenshot({ path: evidence('dismissed-state') });
  await page.keyboard.press('Escape');
  await expect(dialog).toHaveCount(0);
  if (width === 412) await page.locator('[data-mini-player] button').first().click();
  const strip = page.locator('[data-announcement-strip]');
  await expect(strip).toBeVisible();
  expect(await strip.evaluate(el => getComputedStyle(el).wordBreak)).toBe('keep-all');
  await expect(strip).toContainText('외 1개 ›');
  expect(await strip.evaluate(el => el.getBoundingClientRect().height)).toBeGreaterThanOrEqual(44);
  await page.screenshot({ path: evidence('panel-strip') });
  await strip.click();
  await expect(dialog.getByRole('article')).toHaveCount(2);
  expect(await page.evaluate(() => document.documentElement.scrollWidth <= window.innerWidth)).toBe(true);
  if (width === 412) {
    items.push(...Array.from({ length: 8 }, (_, index) => ({ ...items[1]!, id: `extra-${index}`, title: `추가 공지 ${index + 1}`, body: '스크롤해서 읽는 공지예요.\n'.repeat(12) })));
    await page.evaluate(() => window.dispatchEvent(new Event('focus')));
    await expect(dialog.getByRole('article')).toHaveCount(10);
    const list = dialog.locator('[data-announcement-popup]');
    expect(await list.evaluate(el => el.scrollHeight > el.clientHeight)).toBe(true);
    const confirm = dialog.getByRole('button', { name: ko.studioAnnouncement.visitorConfirm });
    const before = await confirm.boundingBox();
    await dialog.getByRole('checkbox').last().check();
    await expect(confirm).toBeVisible();
    expect((await confirm.boundingBox())!.y).toBe(before!.y);
    await page.screenshot({ path: evidence('phone-scroll-fixed-confirm') });
    await confirm.click();
    await expect(dialog).toHaveCount(0);
  }
});
