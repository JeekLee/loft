import { mkdir } from 'node:fs/promises';
import { StudioKind } from '@loft/protocol';
import { expect, test, type Page } from './hermetic-fixtures';
import { fakeWorld, freezeClock, pauseFixedClock, gotoFixture } from './support';
import type { components } from '../src/shared/api/http/schema';
type Gathering = components['schemas']['GatheringItem'];
const NOW = Date.parse('2026-11-19T12:30:00Z');
const allocated = { kind: 'STUDIO' as const, studioId: 'studio-1', studioKind: 'ALLOCATED' as const, floor: 3, slot: 2, name: '비밀 작업실' };
const publicVenue = (slot: number) => ({ ...allocated, studioId: `public-${slot}`, studioKind: 'PUBLIC' as const, floor: 1, slot, name: `공개 작업실 ${slot}` });
const base: Gathering = { id: 'live-friend', title: '새벽 어쿠스틱 라이브', description: '직접 만든 곡 6곡을 불러요. 늦게 와도 괜찮아요.', kind: 'PERFORMANCE', venue: allocated, startsAt: '2026-11-19T12:00:00Z', endsAt: '2026-11-19T14:00:00Z', scheduledEndsAt: '2026-11-19T14:00:00Z', state: 'LIVE', version: 1, cancelReason: null, ownerIsFriend: true, invitedCount: 12, notifyFriends: true };
const upcoming: Gathering = { ...base, id: 'upcoming', title: '비 오는 날 플레이리스트 같이 듣기', description: '각자 한 곡씩 큐에 올려 주세요.', kind: 'LISTENING', startsAt: '2026-11-23T11:00:00Z', endsAt: '2026-11-23T13:00:00Z', scheduledEndsAt: '2026-11-23T13:00:00Z', state: 'SCHEDULED', invitedCount: 0, notifyFriends: false, ownerIsFriend: false };
const ended: Gathering = { ...base, id: 'ended', title: '지난 모임', startsAt: '2026-11-18T12:00:00Z', endsAt: '2026-11-18T14:00:00Z', state: 'ENDED' };
const publicLive: Gathering = { ...base, id: 'public-live', title: '금요일 밤 공개 작업실 음감회', description: 'JeekRin 플레이리스트를 처음부터 끝까지 들어요.', kind: 'LISTENING', venue: publicVenue(1), ownerIsFriend: false, endsAt: '2026-11-19T15:00:00Z' };
function state(item: Gathering, now: number) { return item.state === 'CANCELLED' ? item.state : now < Date.parse(item.startsAt) ? 'SCHEDULED' : now < Date.parse(item.endsAt) ? 'LIVE' : 'ENDED'; }
async function setup(page: Page, view = 'owner', options: { items?: Gathering[]; friendCount?: number; query?: string; fixedClock?: boolean; serverNow?: number } = {}) {
  // Boundary scenarios keep Date fixed through boot, then hand over to a paused clock.
  // A flowing boot plus fixed REST serverNow otherwise shifts the client deadline by cold-boot latency.
  const initialServerNow = options.serverNow ?? NOW;
  const fixedAt = initialServerNow - 3_600_000;
  if (options.fixedClock) await page.clock.setFixedTime(fixedAt);
  const clock = options.fixedClock ? {
    pause: async () => { await pauseFixedClock(page, fixedAt); return fixedAt; },
    runFor: (ms: number) => page.clock.runFor(ms),
  } : await freezeClock(page, NOW);
  let serverNow = initialServerNow;
  const items = options.items ?? [structuredClone(base), structuredClone(upcoming), structuredClone(ended), structuredClone(publicLive), { ...upcoming, id: 'public', venue: publicVenue(1) }];
  let refusal: string | null = null;
  const calls: { method: string; path: string; body: Record<string, unknown> }[] = [];
  const unexpected: string[] = [];
  let reads = 0;
  const active = (venue?: string, past = false) => items.filter(item => (venue === undefined || item.venue.studioId === venue) && (past ? ['ENDED', 'CANCELLED'].includes(state(item, serverNow)) : ['LIVE', 'SCHEDULED'].includes(state(item, serverNow))));
  const pageOf = (rows: Gathering[], owner = false, venue?: string) => ({ items: rows.map(item => ({ ...item, state: state(item, serverNow) })), serverNow: new Date(serverNow).toISOString(), nextChangeAt: rows.flatMap(item => item.state === 'CANCELLED' ? [] : [item.startsAt, item.endsAt]).filter(at => Date.parse(at) > serverNow).sort()[0] ?? null, scheduledCount: rows.filter(item => state(item, serverNow) === 'SCHEDULED').length, maxScheduled: 5, pastCount: active(venue, true).length, ...(owner ? { friendCount: options.friendCount ?? 12 } : {}) });
  await page.route('**/api/**', async route => {
    const request = route.request(), url = new URL(request.url()), path = url.pathname;
    if (!path.startsWith('/api/')) return route.fallback();
    const method = request.method();
    const body = method === 'GET' ? {} : request.postDataJSON() as Record<string, unknown>;
    calls.push({ method, path, body });
    const json = (value: unknown, status = 200) => route.fulfill({ json: value, status });
    if (path === '/api/me/studio/announcements') return json({ items: [], ended: [] });
    if (path === '/api/notices') return json({ notices: [], unread: false });
    if (path === '/api/notices/seen') return route.fulfill({ status: 204 });
    if (path === '/api/me/studio') return json({ studio: { id: 'studio-1', name: '비밀 작업실', locked: false, floor: 3, slot: 2, intro: '', plateColor: null, doorIntro: '', doorPhotoVersion: 0, design: 'default' }, pendingApplication: null });
    if (path === '/api/studios/studio-1/playback') return json({ channelId: 'studio:studio-1', delayMs: 400, queue: [], version: 1 });
    if (path === '/api/admin/studio-applications') return json([]);
    if (path === '/api/admin/studios') return json([{ id: 'studio-1', name: '비밀 작업실', kind: 'ALLOCATED', floor: 3, slot: 2, locked: false, owner: null, allocatedAt: null, doorPhotoVersion: 0, announcementCount: 0 }]);
    if (path === '/api/admin/gatherings/counts') return json({ 'studio-1': active('studio-1').length });
    if (path === '/api/admin/gatherings/venues') return json({ items: ['public-1', 'public-2'].map(venue => ({ venue, liveCount: active(venue).filter(item => state(item, serverNow) === 'LIVE').length, scheduledCount: active(venue).filter(item => state(item, serverNow) === 'SCHEDULED').length })), serverNow: new Date(serverNow).toISOString(), nextChangeAt: items.flatMap(item => [item.startsAt, item.endsAt]).filter(at => Date.parse(at) > serverNow).sort()[0] ?? null });
    if (path === '/api/admin/studios/studio-1/gatherings') return json(pageOf(items.filter(item => item.venue.studioId === 'studio-1')));
    const owner = path.startsWith('/api/me/studio/gatherings');
    const venue = owner ? 'studio-1' : url.searchParams.get('venue') ?? undefined;
    if (method === 'GET' && (path === '/api/gatherings' || /\/(?:studio\/)?gatherings(?:\/past)?$/u.test(path))) { reads++; return json(pageOf(active(venue, path.endsWith('/past')), owner, venue)); }
    if (method !== 'GET' && path.includes('/gatherings')) {
      if (refusal) { const code = refusal; refusal = null; return json({ code, message: 'server refusal' }, 409); }
      const id = path.split('/gatherings/')[1]?.split('/')[0];
      const existing = items.find(item => item.id === id);
      if (method === 'POST' && !id) {
        const start = Date.parse(`${body.date}T${body.start}:00+09:00`);
        let end = Date.parse(`${body.date}T${body.end}:00+09:00`); if (end <= start) end += 86_400_000;
        const item = { ...base, ...body, id: `created-${items.length}`, startsAt: new Date(start).toISOString(), endsAt: new Date(end).toISOString(), scheduledEndsAt: new Date(end).toISOString(), state: 'SCHEDULED' as const, venue: owner ? allocated : publicVenue(venue === 'public-2' ? 2 : 1), invitedCount: body.notifyFriends ? 12 : 0, notifyFriends: !!body.notifyFriends } as Gathering;
        items.push(item); return json({ gathering: item, invitedCount: item.invitedCount }, 201);
      }
      if (existing) {
        if (method === 'PUT') { existing.title = String(body.title); existing.description = String(body.description); existing.kind = body.kind as Gathering['kind']; }
        else if (path.endsWith('/end')) existing.endsAt = new Date(serverNow).toISOString();
        else { existing.state = 'CANCELLED'; existing.cancelReason = path.endsWith('/takedown') ? 'TAKEDOWN' : 'OWNER'; }
        existing.version++; return json(existing);
      }
    }
    unexpected.push(`${method} ${path}`); return json({ code: 'UNSTUBBED' }, 500);
  });
  const world = await fakeWorld(page, { snapshot: () => ({ selfUserId: 'self', seq: 1n, floor: { floorId: view === 'owner' ? '3' : '1', number: view === 'owner' ? 3 : 1, mapId: view === 'owner' ? 'studio' : 'hall-1f' }, presences: [{ userId: 'self', displayName: '새벽' }], ...(view === 'owner' ? { studio: { studioId: 'studio-1', name: '비밀 작업실', ownerUserId: 'self', kind: StudioKind.ALLOCATED, floorId: '3', slot: 2 } } : {}) }), scope: () => ({ worldId: 'loft', ...(view === 'owner' ? { studioId: 'studio-1' } : { floorId: '1' }) }) });
  await gotoFixture(page, `/e2e/fixtures/gathering.html?view=${view}${options.query ?? ''}`);
  return { world, items, calls, reads: () => reads, refuse: (code: string) => { refusal = code; }, clock, setNow: (now: number) => { serverNow = now; }, assertStubbed: () => expect(unexpected).toEqual([]) };
}
async function openEvents(page: Page, width: number) {
  const nav = page.locator('.game-window-grouped-nav');
  if (width === 412) await nav.getByRole('button', { name: '알리기', exact: true }).click();
  await nav.getByRole('tab', { name: /이벤트/ }).click();
  await expect(page.getByRole('button', { name: '+ 이벤트 만들기' })).toBeVisible();
}
async function fillForm(page: Page, title = '새 이벤트') {
  const form = page.getByRole('dialog', { name: '이벤트 만들기', exact: true });
  await form.getByLabel('제목', { exact: true }).fill(title);
  await form.getByLabel('내용', { exact: true }).fill('함께 들어요.');
  await form.getByLabel('날짜', { exact: true }).fill('2026-11-20');
  await form.getByLabel('시작', { exact: true }).fill('21:00');
  await form.getByLabel('끝', { exact: true }).fill('23:00');
  return form;
}
async function capture(page: Page, name: string) {
  await page.evaluate(() => document.fonts.ready);
  expect(await page.evaluate(() => document.documentElement.scrollWidth <= innerWidth)).toBe(true);
  if (process.env.LOFT_WG_EVIDENCE) { await mkdir(process.env.LOFT_WG_EVIDENCE, { recursive: true }); await page.screenshot({ path: `${process.env.LOFT_WG_EVIDENCE}/${name}.png`, fullPage: true }); }
}
for (const width of [1920, 412]) {
  test.describe(`${width}px gatherings`, () => {
    test.use({ viewport: { width, height: width === 1920 ? 1080 : 892 } });
    test('owner creates, edits, cancels, ends, and reads past gatherings', async ({ page }) => {
      const fixture = await setup(page); await openEvents(page, width);
      await expect(page.getByText('예정 1개 · 최대 5개')).toBeVisible();
      await expect(page.getByText('친구 12명에게 쪽지로 알렸어요')).toBeVisible();
      await expect(page.getByText('쪽지로 알리지 않았어요')).toBeVisible();
      await capture(page, `⑤-owner-${width}`);
      await page.getByRole('button', { name: '+ 이벤트 만들기' }).click();
      const form = await fillForm(page);
      await expect(form.getByRole('checkbox')).not.toBeChecked();
      await form.getByRole('checkbox').check();
      await capture(page, `⑥-form-${width}`);
      await form.getByRole('button', { name: '만들기', exact: true }).click();
      const created = page.locator('[data-gathering-id]').filter({ has: page.getByRole('heading', { name: '새 이벤트', exact: true }) });
      await expect(created).toBeVisible();
      const payload = fixture.calls.find(call => call.method === 'POST' && call.path === '/api/me/studio/gatherings')?.body;
      expect(payload).toMatchObject({ notifyFriends: true, kind: 'PERFORMANCE', date: '2026-11-20', start: '21:00', end: '23:00' }); expect(payload?.clientId).toMatch(/^[0-9a-f-]{36}$/u);
      await created.getByRole('button', { name: '고치기' }).click();
      const edit = page.getByRole('dialog', { name: '이벤트 고치기' });
      await expect(edit.getByRole('checkbox')).toHaveCount(0);
      await edit.getByLabel('제목', { exact: true }).fill('고친 이벤트');
      await edit.getByRole('button', { name: '저장', exact: true }).click();
      const changed = page.locator('[data-gathering-id]').filter({ hasText: '고친 이벤트' });
      await changed.getByRole('button', { name: '취소하기' }).click();
      await page.getByRole('dialog', { name: '이벤트를 취소할까요?' }).getByRole('button', { name: '취소하기' }).click();
      await expect(changed).toHaveCount(0);
      const live = page.locator('[data-gathering-id="live-friend"]');
      await live.getByRole('button', { name: '고치기' }).click();
      await expect(page.getByRole('dialog', { name: '이벤트 고치기' }).getByLabel('시작', { exact: true })).toHaveAttribute('readonly', '');
      await page.getByRole('dialog', { name: '이벤트 고치기' }).getByRole('button', { name: '취소', exact: true }).click();
      await live.getByRole('button', { name: '일찍 끝내기' }).click();
      await page.getByRole('dialog', { name: '이벤트를 일찍 끝낼까요?' }).getByRole('button', { name: '일찍 끝내기' }).click();
      await expect(live).toHaveCount(0);
      await page.getByRole('button', { name: '지난 이벤트 3개 보기 ›' }).click();
      await expect(page.getByText('취소됨', { exact: true })).toBeVisible();
      await expect(page.getByText('끝남', { exact: true })).toHaveCount(2);
      fixture.assertStubbed();
    });
    test('hall board lists live first, visits by protocol, and refreshes on push', async ({ page }) => {
      const fixture = await setup(page, 'board');
      await expect(page.getByRole('tab', { name: '이벤트 새' })).toBeVisible();
      const friend = page.locator('[data-gathering-id="live-friend"]');
      await expect(friend).toHaveAttribute('data-focused', 'true');
      await expect(friend.getByText('3층 2번 · 비밀 작업실 · 친구')).toBeVisible();
      await expect(page.locator('[data-gathering-id="public-live"]').getByRole('button', { name: '작업실로 가기 ›' })).toBeVisible();
      await expect(page.locator('[data-gathering-id="upcoming"]').getByRole('button')).toHaveCount(0);
      await capture(page, `③-board-${width}`);
      const visit = friend.getByRole('button', { name: '작업실로 가기 ›' });
      if (width === 412) expect(await visit.evaluate(el => el.getBoundingClientRect().height)).toBeGreaterThanOrEqual(44);
      await visit.click();
      await expect.poll(() => fixture.world.sent.find(message => message.body.case === 'visitGatheringStudio')?.body).toMatchObject({ case: 'visitGatheringStudio', value: { gatheringId: 'live-friend' } });
      fixture.items[0]!.title = '다른 창에서 고친 제목';
      fixture.world.send({ body: { case: 'gatheringsChanged', value: { revision: 2n } } });
      await expect(friend.getByRole('heading', { name: '다른 창에서 고친 제목' })).toBeVisible();
      fixture.assertStubbed();
    });
    test('board presents upcoming and live studio events together', async ({ page }) => {
      const fixture = await setup(page, 'board', { items: [structuredClone(base), structuredClone(upcoming)] });
      await expect(page.locator('[data-gathering-id="live-friend"]').getByRole('button', { name: '작업실로 가기 ›' })).toBeVisible();
      await expect(page.locator('[data-gathering-id="upcoming"]').getByRole('heading', { name: upcoming.title })).toBeInViewport();
      await capture(page, `board-studio-events-${width}`);
      fixture.assertStubbed();
    });
    test('admin manages each venue and takes down allocated studio gatherings', async ({ page }) => {
      const fixture = await setup(page, 'admin');
      await page.getByRole('tab', { name: '이벤트', exact: true }).click();
      await expect(page.getByText('예정 1개 · 진행 중 1개 · 최대 5개')).toBeVisible();
      const venues = page.getByRole('navigation', { name: '이벤트', exact: true });
      await expect(venues.getByRole('button')).toHaveCount(2);
      await expect(venues.getByRole('button', { pressed: true })).toContainText('공개 작업실 1');
      await capture(page, `⑧-admin-${width}`);
      for (const slot of [1, 2]) {
        await page.getByRole('button', { name: new RegExp(`공개 작업실 ${slot}`) }).click();
        await page.getByRole('button', { name: '+ 이벤트 만들기' }).click();
        const form = await fillForm(page, `공개 ${slot} 모임`); await capture(page, `admin-create-${slot}-${width}`); await expect(form.getByRole('checkbox')).toHaveCount(0);
        await form.getByRole('button', { name: '만들기', exact: true }).click();
        await expect(page.getByRole('heading', { name: `공개 ${slot} 모임` })).toBeVisible();
      }
      await page.getByRole('tab', { name: '분양 작업실', exact: true }).click();
      await page.getByRole('button', { name: '이벤트 2개', exact: true }).click();
      const list = page.getByRole('dialog', { name: '비밀 작업실 이벤트', exact: true });
      await expect(list.getByRole('button', { name: '고치기' })).toHaveCount(0);
      await expect(list.getByText('지난 모임')).toBeVisible();
      await capture(page, `moderation-${width}`);
      await list.locator('[data-gathering-id="live-friend"]').getByRole('button', { name: '내리기' }).click();
      await page.getByRole('dialog', { name: '이벤트를 내릴까요?' }).getByRole('button', { name: '내리기' }).click();
      await expect(list.getByText('이벤트를 바꿨어요')).toBeVisible();
      expect(fixture.calls.some(call => call.path.endsWith('/live-friend/takedown') && call.body.version === 1)).toBe(true);
      fixture.assertStubbed();
    });
  });
}
const refusals: Record<string, string> = { 'GTH-006': '예정 이벤트는 장소마다 최대 5개예요', 'GTH-007': '같은 장소의 다른 이벤트와 시간이 겹쳐요', 'GTH-002': '시작 시간이 지났어요', 'GTH-003': '앞으로 30일 안에 시작해야 해요', 'GTH-004': '이벤트는 30분 이상이어야 해요', 'GTH-005': '이벤트는 12시간 이하여야 해요', 'GTH-008': '다른 창에서 바뀌었어요. 새로 읽고 다시 해 주세요' };
for (const [code, copy] of Object.entries(refusals)) test(`server refusal ${code} uses inline Korean copy`, async ({ page }) => {
  const fixture = await setup(page); await openEvents(page, 1920);
  await page.getByRole('button', { name: '+ 이벤트 만들기' }).click();
  const form = await fillForm(page); fixture.refuse(code);
  const before = fixture.reads();
  await form.getByRole('button', { name: '만들기', exact: true }).click();
  await expect(page.getByText(copy, { exact: true })).toBeVisible();
  if (code === 'GTH-008') { await expect(form).toHaveCount(0); expect(fixture.reads()).toBeGreaterThan(before); }
  else await expect(form.getByRole('alert')).toHaveText(copy);
  fixture.assertStubbed();
});
test('open board transitions into live with the server clock offset and no push', async ({ page }) => {
  const next = { ...upcoming, startsAt: new Date(NOW + 60_000).toISOString(), endsAt: new Date(NOW + 3_660_000).toISOString() };
  const fixture = await setup(page, 'board', { items: [next], query: '&focus=missing', fixedClock: true, serverNow: NOW + 59_000 });
  await expect(page.getByRole('tab', { name: '이벤트', exact: true })).toBeVisible();
  // Navigation exists before the HTTP query commits; wait for its scheduled row before advancing time.
  await expect(page.locator('[data-gathering-id="upcoming"]')).toBeVisible();
  await expect(page.getByRole('button', { name: '작업실로 가기 ›' })).toHaveCount(0);
  await fixture.clock.pause();
  const refreshed = page.waitForResponse(response => new URL(response.url()).pathname === '/api/gatherings' && response.ok());
  fixture.setNow(NOW + 60_000);
  // One server second crosses the minute-aligned start without also exercising socket heartbeats.
  await fixture.clock.runFor(1_000);
  await (await refreshed).finished();
  await expect(page.locator('html')).toHaveAttribute('data-gathering-server-now', new Date(NOW + 60_000).toISOString());
  // HTTP completion queues TanStack's zero-delay observer notification after the paused clock stops.
  await fixture.clock.runFor(1);
  await expect(page.getByRole('tab', { name: '이벤트 새' })).toBeVisible();
  await expect(page.getByRole('button', { name: '작업실로 가기 ›' })).toBeVisible();
  expect(fixture.world.cases().filter(value => value === 'joinWorld')).toHaveLength(1);
  fixture.assertStubbed();
});
test('scheduled cap disables creation while a live event does not count', async ({ page }) => {
  const scheduled = Array.from({ length: 5 }, (_, n) => ({ ...upcoming, id: `cap-${n}` }));
  const fixture = await setup(page, 'owner', { items: [base, ...scheduled] });
  await openEvents(page, 1920); await expect(page.getByRole('button', { name: '+ 이벤트 만들기' })).toBeDisabled();
  await expect(page.getByText('예정 5개 · 최대 5개')).toBeVisible(); fixture.assertStubbed();
});
for (const width of [1920, 412]) for (const view of ['owner', 'board', 'admin']) test(`${width}px flag off retains the existing ${view} navigation and makes no gathering calls`, async ({ page }) => {
  await page.setViewportSize({ width, height: width === 1920 ? 1080 : 892 });
  const fixture = await setup(page, view, { query: '&flag=off' });
  await expect(page.getByRole('dialog').or(page.getByRole('heading', { name: '관리자', exact: true }))).toBeVisible();
  await expect(page.getByRole('tab', { name: /이벤트/ })).toHaveCount(0);
  if (view === 'owner') {
    const nav = page.locator('.game-window-grouped-nav');
    if (width === 412) await nav.getByRole('button', { name: '공지', exact: true }).click();
    else await nav.getByRole('tab', { name: '공지', exact: true }).click();
    await expect(page.getByRole('button', { name: '+ 공지 쓰기' })).toBeVisible();
    await expect(nav.getByText('알리기', { exact: true })).toHaveCount(0);
  }
  expect(fixture.calls.filter(call => call.path.includes('gatherings'))).toEqual([]); fixture.assertStubbed();
});
