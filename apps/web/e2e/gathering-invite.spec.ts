import { mkdir } from 'node:fs/promises';
import { StudioKind } from '@loft/protocol';
import { expect, test, type Page } from './hermetic-fixtures';
import { fakeWorld, gotoFixture } from './support';
import type { components } from '../src/shared/api/http/schema';
type Gathering = components['schemas']['GatheringItem'];
type Item = components['schemas']['MessageItem'];
const NOW = Date.parse('2026-11-19T12:30:00Z');
const base: Gathering = { id: 'invite-event', title: '새벽 어쿠스틱 라이브', description: '직접 만든 곡 6곡을 불러요. 늦게 와도 괜찮아요.', kind: 'PERFORMANCE', venue: { kind: 'STUDIO', studioId: 'studio-1', studioKind: 'ALLOCATED', floor: 3, slot: 2, name: '비밀 작업실' }, startsAt: '2026-11-20T12:00:00Z', endsAt: '2026-11-20T14:00:00Z', scheduledEndsAt: '2026-11-20T14:00:00Z', state: 'SCHEDULED', version: 1, cancelReason: null, ownerIsFriend: false, invitedCount: 1, notifyFriends: true };
const counterpart = { userId: 'owner', displayName: '새벽', tag: '1234', friend: true, deleted: false };
function backend(seed = true) {
  const state = { gathering: structuredClone(base), messages: [] as Item[], status: 200, unexpected: [] as string[], calls: [] as string[], created: [] as Record<string, unknown>[] };
  const invite = () => state.messages.push({ id: 'm1', conversationId: 'c1', senderId: 'owner', kind: 'GATHERING_INVITE', gatheringId: state.gathering.id, body: state.gathering.title, createdAt: new Date(NOW).toISOString() });
  if (seed) invite();
  const summary = () => ({ id: 'c1', counterpart, unreadCount: 0, canSend: true, refusal: null, lastMessage: state.messages.length ? { id: state.messages.at(-1)!.id, senderIsMe: state.messages.at(-1)!.senderId === 'friend', kind: state.messages.at(-1)!.kind, preview: state.messages.at(-1)!.kind === 'GATHERING_INVITE' ? state.messages.at(-1)!.body ? `이벤트 초대: ${state.messages.at(-1)!.body}` : '이벤트 초대' : state.messages.at(-1)!.body, createdAt: new Date(NOW).toISOString() } : null });
  async function routes(page: Page) {
    await page.route('**/api/**', async route => {
      const path = new URL(route.request().url()).pathname;
      if (!path.startsWith('/api/')) return route.fallback();
      const method = route.request().method(); state.calls.push(`${method} ${path}`);
      const json = (value: unknown, status = 200) => route.fulfill({ json: value, status });
      if (path === '/api/friends') return json({ friends: [], received: [], sent: [], acceptsRequests: true });
      if (path === '/api/me/blocks') return json([]);
      if (path === '/api/me/conversations') return json({ items: state.messages.length ? [summary()] : [], unreadConversations: 0, nextBefore: null });
      if (path === '/api/me/conversations/c1/messages') return json({ conversation: summary(), items: [...state.messages].reverse(), counterpartReadUpTo: null, nextBefore: null });
      if (path === '/api/me/conversations/c1/read') return json({ conversation: summary(), unreadConversations: 0 });
      if (path === '/api/me/messages') { const body = route.request().postDataJSON(); const message: Item = { id: 'm2', conversationId: 'c1', senderId: 'friend', kind: 'TEXT', gatheringId: null, body: body.body, createdAt: new Date(NOW).toISOString() }; state.messages.push(message); return json({ message, conversation: summary() }, 201); }
      if (path.startsWith('/api/gatherings/')) return state.status === 200 ? json(state.gathering.cancelReason === 'TAKEDOWN' ? { id: base.id, state: 'CANCELLED', takenDown: true } : { ...state.gathering, id: path.split('/').at(-1) }) : json({ code: 'GTH-009' }, state.status);
      const list = { items: [state.gathering], serverNow: new Date(NOW).toISOString(), nextChangeAt: state.gathering.startsAt, friendCount: 1, scheduledCount: 1, maxScheduled: 5, pastCount: 0 };
      if (path === '/api/gatherings') return json(list);
      if (path === '/api/me/studio/gatherings') {
        if (method === 'GET') return json({ ...list, items: state.created.length ? [state.gathering] : [] });
        const body = route.request().postDataJSON() as Record<string, unknown>; state.created.push(body);
        state.gathering = { ...state.gathering, title: String(body.title), description: String(body.description), notifyFriends: !!body.notifyFriends, invitedCount: body.notifyFriends ? 1 : 0 };
        if (body.notifyFriends) invite(); return json({ gathering: state.gathering, invitedCount: state.gathering.invitedCount }, 201);
      }
      if (path === '/api/me/studio') return json({ studio: { id: 'studio-1', name: '비밀 작업실', locked: false, floor: 3, slot: 2, intro: '', plateColor: null, doorPhotoVersion: 0, design: 'default' }, pendingApplication: null });
      if (path === '/api/me/studio/announcements') return json({ items: [], ended: [] });
      if (path === '/api/studios/studio-1/playback') return json({ channelId: 'studio:studio-1', delayMs: 400, queue: [], version: 1 });
      if (path === '/api/notices') return json({ notices: [], unread: false });
      if (path === '/api/notices/seen') return route.fulfill({ status: 204 });
      state.unexpected.push(`${method} ${path}`); return json({ code: 'UNSTUBBED' }, 500);
    });
  }
  return { state, routes };
}
async function setup(page: Page, server = backend(), query = '', owner = false) {
  // Both clocks stay fixed through boot, including every Pong, so cold module load cannot shift state.
  await page.clock.setFixedTime(NOW); await server.routes(page);
  const world = await fakeWorld(page, { serverNow: () => NOW, snapshot: () => ({ selfUserId: owner ? 'owner' : 'friend', seq: 1n, floor: { floorId: owner ? '3' : '1', number: owner ? 3 : 1, mapId: owner ? 'studio' : 'hall-1f' }, presences: [{ userId: owner ? 'owner' : 'friend', displayName: owner ? '새벽' : '하늘' }], ...(owner ? { studio: { studioId: 'studio-1', name: '비밀 작업실', ownerUserId: 'owner', kind: StudioKind.ALLOCATED, floorId: '3', slot: 2 } } : {}) }) });
  await gotoFixture(page, `/e2e/fixtures/gathering-invite.html?${owner ? 'view=owner&' : ''}${query}`);
  return { server, world };
}
async function openCard(page: Page) {
  await page.getByRole('button', { name: /^쪽지함 ·/ }).click();
  await page.getByRole('button', { name: /새벽/ }).click();
  await expect(page.locator('[data-invite-state]').last()).toBeVisible();
}
async function capture(page: Page, name: string) {
  await page.evaluate(() => document.fonts.ready);
  expect(await page.evaluate(() => document.documentElement.scrollWidth <= innerWidth)).toBe(true);
  if (process.env.LOFT_WI_EVIDENCE) { await mkdir(process.env.LOFT_WI_EVIDENCE, { recursive: true }); await page.screenshot({ path: `${process.env.LOFT_WI_EVIDENCE}/${name}.png`, fullPage: true }); }
}
/** Establish a settled-layout reading position before a response can change the scroll extent. */
async function scrollThread(page: Page, destination: { messageId: string } | { bottomGap: number }) {
  if ('messageId' in destination) await page.locator(`[data-message-id="${destination.messageId}"]`).waitFor({ state: 'attached' });
  await page.evaluate(() => document.fonts.ready);
  return page.locator('[data-message-thread]').evaluate(async (el, destination) => {
    // The existing product observer is registered first. Its initial content measurement must finish
    // before an imperative test scroll is treated as a user's established reading position.
    await new Promise<void>(resolve => {
      const observer = new ResizeObserver(() => { observer.disconnect(); resolve(); });
      observer.observe(el.firstElementChild!);
    });
    await new Promise<void>(resolve => {
      const onScroll = () => resolve();
      el.addEventListener('scroll', onScroll, { once: true });
      const before = el.scrollTop;
      if ('bottomGap' in destination) el.scrollTop = el.scrollHeight - el.clientHeight - destination.bottomGap;
      else Array.from(el.querySelectorAll<HTMLElement>('[data-message-id]')).find(row => row.dataset.messageId === destination.messageId)!.scrollIntoView({ block: 'center' });
      // No changed offset means the requested position was already established and emits no event.
      if (el.scrollTop === before) { el.removeEventListener('scroll', onScroll); resolve(); }
    });
    return el.scrollHeight - el.clientHeight - el.scrollTop;
  }, destination);
}
for (const width of [1920, 412]) {
  test.describe(`${width}px invitation`, () => {
    test.use({ viewport: { width, height: width === 1920 ? 1080 : 892 } });
    test('scheduled card, server preview, reply, report affordance and focused board navigation', async ({ page }) => {
      const { server } = await setup(page); await openCard(page);
      const card = page.locator('[data-invite-state="SCHEDULED"]'); await expect(card.getByText(base.title, { exact: true })).toBeVisible();
      if (width === 1920) await expect(page.getByText(`이벤트 초대: ${base.title}`, { exact: true })).toBeVisible();
      await expect(page.getByRole('button', { name: /^쪽지 메뉴/ })).toBeVisible();
      const composer = page.getByRole('textbox', { name: '쪽지 쓰기 (500자까지)' }); await composer.fill('시간 맞춰 갈게요'); await composer.press('Enter'); await expect(page.locator('.message-bubble-text').filter({ hasText: '시간 맞춰 갈게요' })).toBeVisible();
      await capture(page, `scheduled-${width}`);
      await card.getByRole('button', { name: '이벤트 보기 ›' }).click();
      await expect(page.getByRole('tab', { name: /이벤트/, selected: true })).toBeVisible();
      await expect(page.locator(`[data-gathering-id="${base.id}"][data-focused="true"]`)).toBeVisible(); await expect(page.locator('[data-message-thread]')).toHaveCount(0); expect(server.state.unexpected).toEqual([]);
    });
    test('live studio sends VisitGatheringStudio; a push cancels and then takes down a cached title', async ({ page }) => {
      const server = backend(); Object.assign(server.state.gathering, { startsAt: '2026-11-19T12:00:00Z', endsAt: '2026-11-19T14:00:00Z', state: 'LIVE' });
      const { world } = await setup(page, server); await openCard(page); await expect(page.locator('[data-invite-state="LIVE"]')).toBeVisible(); await capture(page, `live-studio-${width}`);
      await page.getByRole('button', { name: '이벤트 보기 ›' }).click(); await expect.poll(() => world.sent.filter(m => m.body.case === 'visitGatheringStudio').map(m => m.body.case === 'visitGatheringStudio' ? m.body.value.gatheringId : '')).toEqual([base.id]);
      Object.assign(server.state.gathering, { state: 'CANCELLED', cancelReason: 'OWNER' }); world.send({ body: { case: 'gatheringsChanged', value: { revision: 1n } } });
      await expect(page.getByText('취소됐어요')).toBeVisible(); await expect(page.getByRole('button', { name: '이벤트 보기 ›' })).toHaveCount(0); await capture(page, `cancelled-${width}`);
      server.state.gathering.cancelReason = 'TAKEDOWN'; world.send({ body: { case: 'gatheringsChanged', value: { revision: 2n } } });
      await expect(page.locator('[data-invite-state="TAKEDOWN"]')).toBeVisible(); await expect(page.locator('[data-message-thread]')).not.toContainText(base.title);
      // The gathering hint alone protects the card above; INV's separate replacement push also neutralizes
      // the loaded thread snapshot and conversation preview, matching the real takedown fan-out.
      const message = server.state.messages[0]!; message.body = '';
      world.send({ body: { case: 'messagesChanged', value: {
        conversation: { id: 'c1', counterpart, unreadCount: 0, canSend: true, lastMessage: { id: message.id, senderIsMe: false, kind: 'GATHERING_INVITE', preview: '이벤트 초대', createdAtMs: BigInt(NOW) } },
        added: [], redacted: [{ message: { ...message, gatheringId: message.gatheringId ?? undefined, createdAtMs: BigInt(NOW) }, preview: '이벤트 초대' }], unreadConversations: 0,
      } } });
      await expect(page.getByText(base.title, { exact: false })).toHaveCount(0);
      await capture(page, `takedown-${width}`); expect(server.state.unexpected).toEqual([]);
    });
    test('live hall routes to highlighted board row', async ({ page }) => {
      const server = backend(); Object.assign(server.state.gathering, { startsAt: '2026-11-19T12:00:00Z', endsAt: '2026-11-19T14:00:00Z', state: 'LIVE', venue: { ...base.venue, kind: 'HALL' } });
      const { world } = await setup(page, server); await openCard(page); await expect(page.locator('[data-invite-state="LIVE"]')).toBeVisible(); await capture(page, `live-hall-${width}`);
      await page.getByRole('button', { name: '이벤트 보기 ›' }).click(); await expect(page.locator('[data-gathering-id][data-focused="true"]')).toBeVisible(); expect(world.cases()).not.toContain('visitGatheringStudio'); expect(server.state.unexpected).toEqual([]);
    });
    for (const state of ['ended', '404', 'error', 'redacted'] as const) test(`${state} neutral card`, async ({ page }) => {
      const server = backend();
      if (state === 'ended') Object.assign(server.state.gathering, { startsAt: '2026-11-19T10:00:00Z', endsAt: '2026-11-19T11:00:00Z', state: 'ENDED' });
      else if (state === 'redacted') server.state.messages[0]!.body = '';
      else server.state.status = state === '404' ? 404 : 500;
      await setup(page, server); await openCard(page); await expect(page.getByText(state === 'redacted' ? '취소됐어요' : '끝났어요')).toBeVisible();
      await expect(page.getByRole('button', { name: '이벤트 보기 ›' })).toHaveCount(0);
      if (state !== 'ended') await expect(page.locator('[data-message-thread]')).not.toContainText(base.title);
      await capture(page, `${state}-${width}`); expect(server.state.unexpected).toEqual([]);
    });
    for (const redacted of [false, true]) test(`flag off text fallback (redacted=${redacted}) without detail fetch`, async ({ page }) => {
      const server = backend(); if (redacted) server.state.messages[0]!.body = ''; await setup(page, server, 'flag=off'); await openCardText(page, redacted ? '이벤트 초대' : base.title); expect(server.state.calls).not.toContain('GET /api/gatherings/invite-event'); expect(server.state.unexpected).toEqual([]);
    });
    for (const history of [false, true]) for (const outcome of ['scheduled', 'cancelled', 'takedown', '404'] as const) test(`held ${outcome} resolution preserves the last visible message (history=${history})`, async ({ page }) => {
      const { server } = await setup(page);
      const invite = server.state.messages[0]!;
      server.state.messages.unshift(...Array.from({ length: 20 }, (_, n) => ({ ...invite, id: `a${String(n).padStart(3, '0')}`, kind: 'TEXT' as const, gatheringId: null, body: `지난 쪽지 ${n}` })));
      server.state.messages.push({ ...invite, id: 'n000', senderId: 'friend', kind: 'TEXT', gatheringId: null, body: '마지막 쪽지 기준점' });
      if (history) server.state.messages.push(...Array.from({ length: 20 }, (_, n) => ({ ...invite, id: `z${String(n).padStart(3, '0')}`, kind: 'TEXT' as const, gatheringId: null, body: `다음 쪽지 ${n}` })));
      let release!: () => void; const ready = new Promise<void>(resolve => { release = resolve; });
      await page.route('**/api/gatherings/invite-event', async route => {
        await ready;
        await route.fulfill(outcome === '404' ? { status: 404, json: { code: 'GTH-009' } } : { json: outcome === 'takedown' ? { id: base.id, state: 'CANCELLED', takenDown: true } : { ...server.state.gathering, ...(outcome === 'cancelled' ? { state: 'CANCELLED', cancelReason: 'OWNER' } : {}) } });
      });
      try {
        await page.getByRole('button', { name: /^쪽지함 ·/ }).click(); await page.getByRole('button', { name: /새벽/ }).click();
        const last = page.locator('[data-message-id="n000"]');
        if (history) await scrollThread(page, { messageId: 'n000' });
        await expect(last).toBeVisible();
        const card = page.locator('[data-invite-state="LOADING"]'); await expect(card.getByRole('status')).toBeVisible();
        await page.evaluate(() => document.fonts.ready);
        const before = await last.boundingBox();
        await capture(page, `loading-${outcome}-${history ? "history" : "bottom"}-${width}`);
        if (!history && outcome === 'scheduled') await capture(page, `loading-${width}`);
        release();
        await expect(page.locator('[data-invite-state]')).toHaveAttribute('data-invite-state', outcome === 'scheduled' ? 'SCHEDULED' : outcome === 'cancelled' ? 'CANCELLED' : outcome === 'takedown' ? 'TAKEDOWN' : 'ENDED');
        await expect.poll(async () => Math.abs((await last.boundingBox())!.y - before!.y)).toBeLessThanOrEqual(1);
        await expect(last).toBeVisible(); await capture(page, `resolved-${outcome}-${history ? "history" : "bottom"}-${width}`);
        if (outcome !== 'scheduled') expect((await page.locator('[data-invite-state]').boundingBox())!.height).toBeLessThan(180);
      } finally { release(); }
      expect(server.state.unexpected).toEqual([]);
    });
    test('history reads remain anchored when a card shrinks near the bottom', async ({ page }) => {
      const { server, world } = await setup(page); const invite = server.state.messages[0]!;
      server.state.messages.unshift(...Array.from({ length: 20 }, (_, n) => ({ ...invite, id: `a${String(n).padStart(3, '0')}`, kind: 'TEXT' as const, gatheringId: null, body: `지난 쪽지 ${n}` })));
      server.state.messages.push(...Array.from({ length: 3 }, (_, n) => ({ ...invite, id: `n${String(n).padStart(3, '0')}`, kind: 'TEXT' as const, gatheringId: null, body: `기준 쪽지 ${n}` })));
      await page.getByRole('button', { name: /^쪽지함 ·/ }).click(); await page.getByRole('button', { name: /새벽/ }).click();
      await expect(page.locator('[data-invite-state="SCHEDULED"]')).toBeVisible();
      await page.evaluate(() => document.fonts.ready);
      expect(await scrollThread(page, { bottomGap: 40 })).toBe(40);
      const target = page.locator('[data-message-id="n000"]'); await expect(target).toBeVisible(); const before = await target.boundingBox();
      Object.assign(server.state.gathering, { state: 'CANCELLED', cancelReason: 'TAKEDOWN' });
      world.send({ body: { case: 'gatheringsChanged', value: { revision: 1n } } });
      await expect(page.locator('[data-invite-state="TAKEDOWN"]')).toBeVisible();
      await expect.poll(async () => Math.abs((await target.boundingBox())!.y - before!.y)).toBeLessThanOrEqual(1);
      expect(server.state.unexpected).toEqual([]);
    });
    test('history reads only visible invitations and push refetches only the viewport', async ({ page }) => {
      const server = backend(); const original = server.state.messages[0]!;
      server.state.messages = Array.from({ length: 20 }, (_, n) => ({ ...original, id: `m${String(n).padStart(3, '0')}`, gatheringId: `invite-${n}` }));
      const { world } = await setup(page, server); await openCard(page);
      const reads = () => server.state.calls.filter(call => call.startsWith('GET /api/gatherings/invite-')).map(call => call.split('/').at(-1)!);
      const visible = () => page.locator('[data-message-thread]').evaluate(el => {
        const root = el.getBoundingClientRect();
        return Array.from(el.querySelectorAll<HTMLElement>('[data-invite-id]')).filter(card => { const box = card.getBoundingClientRect(); return box.bottom > root.top - 220 && box.top < root.bottom + 220; }).map(card => ({ id: card.dataset.inviteId!, loading: card.dataset.inviteState === 'LOADING' }));
      });
      await expect.poll(async () => (await visible()).filter(card => card.loading).length).toBe(0);
      const initial = reads(); expect(initial.length).toBeGreaterThan(0);
      // Max phone scroller 650px + two 220px overscans, divided by the compact row (~110px), plus rounding.
      expect(initial.length).toBeLessThanOrEqual(12); expect(new Set(initial).size).toBe(initial.length); expect(initial).not.toContain('invite-0'); await capture(page, `viewport-newest-${width}`);
      const active = (await visible()).map(card => card.id).sort(); const before = reads().length;
      world.send({ body: { case: 'gatheringsChanged', value: { revision: 1n } } });
      await expect.poll(() => reads().slice(before).sort()).toEqual(active);
      await page.locator('[data-message-id="m000"]').evaluate(el => el.scrollIntoView({ block: 'start' }));
      await expect(page.locator('[data-invite-id="invite-0"]')).toHaveAttribute('data-invite-state', 'SCHEDULED');
      expect(reads()).toContain('invite-0'); await capture(page, `viewport-oldest-${width}`); expect(server.state.unexpected).toEqual([]);
    });
    test('sent invitations use the same card without a received-message report menu', async ({ page }) => {
      const server = backend(); server.state.messages[0]!.senderId = 'friend'; await setup(page, server); await openCard(page);
      await expect(page.locator('[data-message-id][data-own="true"] [data-invite-state="SCHEDULED"]')).toContainText(base.title);
      await expect(page.getByRole('button', { name: /^쪽지 메뉴/ })).toHaveCount(0); await capture(page, `sent-${width}`); expect(server.state.unexpected).toEqual([]);
    });
    for (const notify of [true, false]) test(`friend checkbox creates invitation only when checked (${notify})`, async ({ page, context }) => {
      const server = backend(false); await setup(page, server, '', true);
      const nav = page.locator('.game-window-grouped-nav'); if (width === 412) await nav.getByRole('button', { name: '알리기', exact: true }).click(); await nav.getByRole('tab', { name: /이벤트/ }).click();
      await page.getByRole('button', { name: '+ 이벤트 만들기' }).click(); const form = page.getByRole('dialog', { name: '이벤트 만들기', exact: true });
      await form.getByLabel('제목', { exact: true }).fill(base.title); await form.getByLabel('내용', { exact: true }).fill(base.description); await form.getByLabel('날짜', { exact: true }).fill('2026-11-20'); await form.getByLabel('시작', { exact: true }).fill('21:00'); await form.getByLabel('끝', { exact: true }).fill('23:00');
      await expect(form.getByRole('checkbox')).not.toBeChecked(); if (notify) await form.getByRole('checkbox').check(); await form.getByRole('button', { name: '만들기', exact: true }).click(); await expect(page.getByText(notify ? '친구 1명에게 쪽지로 알렸어요' : '쪽지로 알리지 않았어요')).toBeVisible(); expect(server.state.created[0]?.notifyFriends).toBe(notify);
      const friend = await context.newPage(); await setup(friend, server); if (notify) { await openCard(friend); await expect(friend.locator('[data-invite-state="SCHEDULED"]')).toContainText(base.title); await capture(friend, `created-friend-${width}`); } else { await friend.getByRole('button', { name: /^쪽지함 ·/ }).click(); await expect(friend.getByText('주고받은 쪽지가 없어요.')).toBeVisible(); expect(server.state.messages).toEqual([]); } await friend.close(); expect(server.state.unexpected).toEqual([]);
    });
  });
}
async function openCardText(page: Page, title: string) { await page.getByRole('button', { name: /^쪽지함 ·/ }).click(); await page.getByRole('button', { name: /새벽/ }).click(); await expect(page.locator('.message-bubble-text')).toHaveText(title); await expect(page.locator('[data-invite-state]')).toHaveCount(0); }
