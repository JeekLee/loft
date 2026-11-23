import { expect, test } from './support/diagnostics';
import { gatheringForm, gatheringOwner } from './gathering-page';
import { revokeAllNamed } from './live-client';
import { randomUUID } from 'node:crypto';
import { ApiSession } from './live-client';
import { befriend, person, ko, holdSocket, releaseSocket } from './messages-page';
import { closeOpened } from './playback-page';
import { allocateGathering, advanceGatherings, boardEvents, computerEvents, createGatheringUi, createGatheringApi, editGatheringUi, enterGatheringStudio, fillGathering, gatheringAction, gatheringNow, ownerEvents, resetGatherings, prepareGatherings, row, recordGatheringTraffic } from './gathering-page';
import { openEasel } from './easel-page';
import { devLogin } from './dev-login';
import { E2E_ADMIN_EMAIL } from './admin-email';
import { newPage, pageApi } from './world-page';
import { track } from './playback-page';

const prefix = 'E2E M23 L ';

test('ending early frees the venue for an immediate event at the form’s current minute', async () => {
  const { owner, admin } = await gatheringOwner(prefix);
  try {
    const clock = await owner.ok<{ serverNow: string }>('GET', '/api/me/studio/gatherings');
    const form = gatheringForm('일찍 끝내는 모임', Date.parse(clock.serverNow));
    const created = await owner.ok<{ gathering: { id: string; version: number; state: string } }>('POST', '/api/me/studio/gatherings', form);
    expect(created.gathering.state).toBe('LIVE');
    const ended = await owner.ok<{ state: string; endsAt: string }>('POST', `/api/me/studio/gatherings/${created.gathering.id}/end`, { version: created.gathering.version });
    expect(ended.state).toBe('ENDED');
    const after = await owner.ok<{ serverNow: string }>('GET', '/api/me/studio/gatherings');
    const replacement = await owner.call('POST', '/api/me/studio/gatherings', gatheringForm('바로 다음 모임', Date.parse(after.serverNow)));
    const result = await replacement.json();
    expect(replacement.status, JSON.stringify({ ended, result })).toBe(201);
    expect(result.gathering.state).toBe('LIVE');
  } finally {
    await revokeAllNamed(admin, prefix);
  }
});


// Every time jump is isolated to gathering; cleanup executes even when the product regression is RED.
test.beforeEach(async () => { await prepareGatherings(await ApiSession.admin()); });
test.afterEach(async () => {
  await closeOpened();
  const admin = await ApiSession.admin();
  try { await revokeAllNamed(admin, prefix); } finally { await resetGatherings(admin); }
});

test('owner computer creates and an open friend hall board receives the event without reload', async ({ browser, baseURL }) => {
  const run = randomUUID().slice(0, 5), admin = await ApiSession.admin();
  const a = await person(browser, baseURL, `주인${run}`, 'm23-owner');
  const b = await person(browser, baseURL, `친구${run}`, 'm23-friend');
  await befriend(a, b);
  const name = `${prefix}${run}`, room = await allocateGathering(a.page, admin, name);
  await enterGatheringStudio(a.page, room);
  await computerEvents(a.page);
  const board = await boardEvents(b.page);
  const data = gatheringForm('복도에서 만나요', await gatheringNow(a.page) + 120_000);
  const beforeCreate = b.wire.length;
  const { gathering: event, invitedCount } = await createGatheringUi(a.page, data);
  expect(event.notifyFriends).toBe(false);
  expect(invitedCount).toBe(0);
  await expect(row(ownerEvents(a.page), event.id)).toContainText(ko.gathering.notNotified);
  await expect(row(board, event.id)).toContainText(`${room.floor}층 ${room.slot}번 · ${name} · 친구`);
  expect(b.wire.slice(beforeCreate).some(f => f.body.case === 'gatheringsChanged')).toBe(true);
  expect(b.navigations()).toBe(0);
});

test('real server validation returns Korean inline errors through the owner form', async ({ browser, baseURL }) => {
  const admin = await ApiSession.admin(), a = await person(browser, baseURL, '검증주인', 'm23-validation');
  const room = await allocateGathering(a.page, admin, `${prefix}${randomUUID().slice(0, 6)}`);
  await enterGatheringStudio(a.page, room); await computerEvents(a.page);
  const now = await gatheringNow(a.page), valid = gatheringForm('서버 검증', now + 3_600_000);
  await createGatheringApi(a.page, gatheringForm('이미 있는 이벤트', now + 7_200_000));
  // Keep UI fields valid while altering only the outgoing request: no server response or endpoint is stubbed.
  // This proves authoritative validation and the form's actual mapping of each real refusal.
  for (const [code, patch] of [
    ['GTH-007', gatheringForm('겹침', now + 7_200_000)],
    ['GTH-003', gatheringForm('너무 먼 시작', now + 31 * 86_400_000)],
    ['GTH-004', { ...valid, end: gatheringForm('', now + 3_600_000 + 10 * 60_000).start }],
  ] as const) {
    await ownerEvents(a.page).getByRole('button', { name: ko.gathering.create, exact: true }).click();
    const form = await fillGathering(a.page, valid);
    const path = '**/api/me/studio/gatherings';
    await a.page.route(path, route => route.request().method() === 'POST' ? route.continue({ postData: JSON.stringify({ ...route.request().postDataJSON(), ...patch, clientId: randomUUID() }) }) : route.continue());
    const response = a.page.waitForResponse(r => new URL(r.url()).pathname === '/api/me/studio/gatherings' && r.request().method() === 'POST');
    await form.getByRole('button', { name: ko.gathering.submit, exact: true }).click();
    const refused = await response;
    expect((await refused.json()).code).toBe(code);
    await expect(form.getByRole('alert')).toHaveText(ko.gathering.errors[code]);
    await a.page.unroute(path);
    await form.getByRole('button', { name: ko.gathering.cancel, exact: true }).click();
  }
});

test('a disconnected owner form receives the real sixth scheduled refusal inline', async ({ browser, baseURL }) => {
  const admin = await ApiSession.admin(), a = await person(browser, baseURL, '상한주인', 'gathering-cap', undefined, { socket: true });
  const room = await allocateGathering(a.page, admin, `${prefix}${randomUUID().slice(0, 6)}`);
  await enterGatheringStudio(a.page, room); await computerEvents(a.page);
  const now = await gatheringNow(a.page);
  await createGatheringUi(a.page, gatheringForm('첫 예약', now + 7_200_000));
  await ownerEvents(a.page).getByRole('button', { name: ko.gathering.create, exact: true }).click();
  const form = await fillGathering(a.page, gatheringForm('여섯 번째 예약', now + 3_600_000));
  // Real HTTP remains online while the existing socket helper holds reconnect: the form keeps its old list.
  await holdSocket(a.page);
  try {
    for (let i = 0; i < 4; i++) await createGatheringApi(a.page, gatheringForm(`경쟁 예약 ${i}`, now + (4 + i * 2) * 3_600_000));
    const response = a.page.waitForResponse(r => new URL(r.url()).pathname === '/api/me/studio/gatherings' && r.request().method() === 'POST');
    await form.getByRole('button', { name: ko.gathering.submit, exact: true }).click();
    const refused = await response;
    expect(refused.status()).toBe(409);
    expect(await refused.json()).toMatchObject({ code: 'GTH-006' });
    await expect(form.getByRole('alert')).toHaveText(ko.gathering.errors['GTH-006']);
  } finally { await releaseSocket(a.page); }
});

test('admin public studio UI creation and allocated studio moderation push to an open hall board', async ({ browser, baseURL }) => {
  const admin = await ApiSession.admin(), run = randomUUID().slice(0, 5);
  const a = await person(browser, baseURL, `관리${run}`, 'moderated-owner');
  const b = await person(browser, baseURL, `구경${run}`, 'moderated-guest');
  const name = `${prefix}${run}`;
  await allocateGathering(a.page, admin, name);
  const now = await gatheringNow(a.page);
  const { gathering: event } = await createGatheringApi(a.page, gatheringForm('관리자가 내릴 모임', now + 3_600_000));
  const board = await boardEvents(b.page);
  await expect(row(board, event.id)).toContainText(event.title);
  const page = track(await newPage(browser, baseURL));
  await devLogin(page, E2E_ADMIN_EMAIL); await page.goto('/admin');
  await page.getByRole('tab', { name: ko.admin.tabs.gatherings, exact: true }).click();
  await page.getByRole('button', { name: /^공개 작업실 1/u }).click();
  await page.getByRole('button', { name: ko.gathering.create, exact: true }).click();
  const form = await fillGathering(page, gatheringForm(`공개 작업실 모임 ${run}`, await gatheringNow(a.page)));
  const created = page.waitForResponse(r => new URL(r.url()).pathname === '/api/admin/gatherings' && r.request().method() === 'POST');
  await form.getByRole('button', { name: ko.gathering.submit, exact: true }).click();
  const response = await created;
  expect(response.status()).toBe(201);
  const publicEvent = (await response.json()).gathering as { id: string; version: number };
  try {
    await expect(row(board, publicEvent.id).getByRole('button', { name: ko.gathering.visit })).toBeVisible();
    await page.getByRole('tab', { name: ko.admin.tabs.studios, exact: true }).click();
    await page.getByRole('listitem').filter({ hasText: name }).getByRole('button', { name: '이벤트 1개', exact: true }).click();
    const moderation = page.getByRole('dialog', { name: `${name} 이벤트`, exact: true });
    await row(moderation, event.id).getByRole('button', { name: ko.gathering.takedown, exact: true }).click();
    await page.getByRole('dialog', { name: ko.gathering.confirmTitle.takedown, exact: true }).getByRole('button', { name: ko.gathering.takedown, exact: true }).click();
    await expect(row(board, event.id)).toHaveCount(0);
    expect(b.navigations()).toBe(0);
  } finally { await admin.ok('POST', `/api/admin/gatherings/${publicEvent.id}/takedown`, { version: publicEvent.version }); }
});

test('stale editor refetches after a competing edit from another session tab via HTTP', async ({ browser, baseURL }) => {
  const admin = await ApiSession.admin(), a = await person(browser, baseURL, '동시주인', 'stale-owner');
  const room = await allocateGathering(a.page, admin, `${prefix}${randomUUID().slice(0, 6)}`);
  await enterGatheringStudio(a.page, room); await computerEvents(a.page);
  const data = gatheringForm('두 창의 이벤트', await gatheringNow(a.page) + 3_600_000);
  const { gathering: event } = await createGatheringUi(a.page, data);
  await row(ownerEvents(a.page), event.id).getByRole('button', { name: ko.gathering.edit, exact: true }).click();
  const form = await fillGathering(a.page, { ...data, title: '오래된 창의 수정' }, true);
  // R32: a second world tab replaces the first (4409), existing behaviour not tested here.
  // This second session tab uses real HTTP without replacing the first world.
  const second = await a.page.context().newPage();
  const changed = await (await pageApi(second, 'PUT', `/api/me/studio/gatherings/${event.id}`, { ...data, title: '다른 창에서 먼저 저장', version: event.version })).json();
  expect(changed.version).toBeGreaterThan(event.version);
  const refused = a.page.waitForResponse(r => new URL(r.url()).pathname.endsWith(`/gatherings/${event.id}`) && r.request().method() === 'PUT');
  await form.getByRole('button', { name: ko.gathering.save, exact: true }).click();
  expect(await (await refused).json()).toMatchObject({ code: 'GTH-008' });
  await expect(form).toHaveCount(0);
  await expect(ownerEvents(a.page)).toContainText(ko.gathering.errors['GTH-008']);
  await expect(row(ownerEvents(a.page), event.id)).toContainText(changed.title);
  await second.close();
});

test('LIVE edit and early end push to a continuously open hall board', async ({ browser, baseURL }) => {
  const run = randomUUID().slice(0, 5), admin = await ApiSession.admin();
  const a = await person(browser, baseURL, `진행${run}`, 'live-owner');
  const b = await person(browser, baseURL, `관람${run}`, 'live-friend');
  const room = await allocateGathering(a.page, admin, `${prefix}${run}`);
  await enterGatheringStudio(a.page, room); await computerEvents(a.page);
  const { gathering: event } = await createGatheringUi(a.page, gatheringForm('진행 중에 고칠 모임', await gatheringNow(a.page) + 120_000));
  const updatedBoard = await boardEvents(b.page);
  await advanceGatherings(admin, 120_000);
  await expect(row(ownerEvents(a.page), event.id)).toHaveAttribute('data-state', 'LIVE');
  await expect(row(updatedBoard, event.id)).toHaveAttribute('data-state', 'LIVE');
  const later = gatheringForm('끝 시간을 고쳤어요', Date.parse(event.startsAt));
  later.end = gatheringForm('', Date.parse(event.startsAt) + 60 * 60_000).end;
  await editGatheringUi(a.page, event, later);
  await expect(row(updatedBoard, event.id)).toContainText(later.title);
  const expectedEnd = new Date(Date.parse(event.startsAt) + 2 * 60 * 60_000).toISOString();
  expect(expectedEnd).not.toBe(new Date(event.endsAt).toISOString());
  const refetch = await a.page.request.get('/api/me/studio/gatherings');
  expect(refetch.status()).toBe(200);
  const persisted = await refetch.json();
  expect(new Date(persisted.items.find((item: { id: string }) => item.id === event.id).endsAt).toISOString()).toBe(expectedEnd);
  await expect(row(updatedBoard, event.id)).toContainText(`~ ${later.end === '00:00' ? '24:00' : later.end}`);
  const finalBoard = updatedBoard;
  await gatheringAction(a.page, event.id, 'end');
  await expect(row(finalBoard, event.id)).toHaveCount(0);
  expect(b.navigations()).toBe(0);
});

test('owner computer create pushes the same event to an already open friend door easel', async ({ browser, baseURL }) => {
  const run = randomUUID().slice(0, 5), admin = await ApiSession.admin();
  const a = await person(browser, baseURL, `게시${run}`, 'easel-create-owner');
  const b = await person(browser, baseURL, `친구${run}`, 'easel-create-reader');
  await befriend(a, b);
  const name = `${prefix}${run}`, room = await allocateGathering(a.page, admin, name);
  await enterGatheringStudio(a.page, room); await computerEvents(a.page);
  const easel = await openEasel(b.page, room, name);
  await expect(easel.getByText(ko.gathering.empty, { exact: true })).toBeVisible();
  const from = b.wire.length;
  const { gathering: event } = await createGatheringUi(a.page, gatheringForm('이젤에 실시간으로 올라와요', await gatheringNow(a.page) + 120_000));
  await expect(row(easel, event.id)).toContainText(event.title);
  expect(b.wire.slice(from).some(f => f.body.case === 'gatheringsChanged')).toBe(true);
  expect(b.navigations()).toBe(0);
});

test('LIVE studio row visits the real gathering studio directly from the hall', async ({ browser, baseURL }) => {
  const { owner, room } = await gatheringOwner(prefix);
  const traffic: ReturnType<typeof recordGatheringTraffic> = [];
  const b = await person(browser, baseURL, '이벤트방문', 'gathering-visit', undefined, { beforeWorld: page => { recordGatheringTraffic(page, traffic); } });
  const me = await owner.ok<{ id: string }>('GET', '/api/me');
  await owner.ok('POST', '/api/friends/requests', { userId: b.id });
  await pageApi(b.page, 'POST', `/api/friends/requests/${me.id}/accept`);
  const { serverNow } = await owner.ok<{ serverNow: string }>('GET', '/api/me/studio/gatherings');
  const { gathering: event } = await owner.ok<{ gathering: { id: string; state: string } }>('POST', '/api/me/studio/gatherings', gatheringForm('바로 방문하는 모임', Date.parse(serverNow)));
  expect(event.state).toBe('LIVE');
  const board = await boardEvents(b.page);
  await expect(row(board, event.id)).toHaveAttribute('data-state', 'LIVE');
  const from = traffic.length;
  await row(board, event.id).getByRole('button', { name: ko.gathering.visit, exact: true }).click();
  const destination = () => traffic.findIndex((message, index) => index >= from && message.direction === 'received' && message.kind === 'studioEntered' && message.target === room.studioId);
  await expect.poll(destination).toBeGreaterThanOrEqual(from);
  const transition = traffic.slice(from, destination() + 1);
  expect(transition.filter(message => message.direction === 'sent' && message.kind === 'visitGatheringStudio')).toEqual([{ direction: 'sent', kind: 'visitGatheringStudio', target: event.id }]);
  expect(transition.filter(message => message.direction === 'sent' && ['move', 'enterStudio', 'leaveStudio', 'useElevator'].includes(message.kind))).toEqual([]);
  await expect.poll(() => b.wire.filter(message => message.body.case === 'studioEntered' && message.body.value.studio?.studioId === room.studioId).length).toBe(1);
  await expect(board).toHaveCount(0);
  await expect.poll(async () => (await import('./world-page').then(({ mapView }) => mapView(b.page)))?.mapId).toBe('studio');
  expect(b.navigations()).toBe(0);
});
