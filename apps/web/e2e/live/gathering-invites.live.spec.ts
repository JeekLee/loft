import { randomUUID } from 'node:crypto';
import type { components } from '../../src/shared/api/http/schema';
import { expect, test } from './support/diagnostics';
import { ApiSession, revokeAllNamed } from './live-client';
import { befriend, conversations, ko, messagesWindow, notifications, openConversation, openMessages, person, thread } from './messages-page';
import { closeOpened } from './playback-page';
import { pageApi } from './world-page';
import { allocateGathering, computerEvents, createGatheringUi, enterGatheringStudio, gatheringForm, gatheringNow, gatheringOwner, ownerEvents, PREFIX, resetGatherings, row } from './gathering-page';

test.beforeEach(async () => { await resetGatherings(await ApiSession.admin()); });
test.afterEach(async () => {
  await closeOpened();
  const admin = await ApiSession.admin();
  try { await revokeAllNamed(admin, PREFIX); } finally { await resetGatherings(admin); }
});

test('real invitation fanout, push, current card, reply and daily cap', async ({ browser, baseURL }) => {
  const run = randomUUID().slice(0, 4), admin = await ApiSession.admin();
  const a = await person(browser, baseURL, `초대${run}`, 'invite-owner');
  const b = await person(browser, baseURL, `수신${run}`, 'invite-friend');
  const c = await ApiSession.onboarded(`거절${run}`, 'invite-nobody');
  const cViewer = await c.ok<{ id: string }>('GET', '/api/me');
  await befriend(a, b);
  await pageApi(a.page, 'POST', '/api/friends/requests', { userId: cViewer.id });
  await c.ok('POST', `/api/friends/requests/${a.id}/accept`);
  await c.ok('PUT', '/api/me/message-settings', { receive: 'NOBODY' });
  const room = await allocateGathering(a.page, admin, `${PREFIX}${run}`);
  await enterGatheringStudio(a.page, room); await computerEvents(a.page);
  await openMessages(b.page, 0);
  const data = { ...gatheringForm('초대할 모임', await gatheringNow(a.page) + 3_600_000), notifyFriends: true };
  const { gathering: event, invitedCount } = await createGatheringUi(a.page, data);
  expect(invitedCount).toBe(1);
  await expect(row(ownerEvents(a.page), event.id)).toContainText('친구 1명에게 쪽지로 알렸어요');
  await expect(messagesWindow(b.page)).toContainText(`이벤트 초대: ${event.title}`);
  expect(b.wire.some(f => f.body.case === 'messagesChanged')).toBe(true);
  expect((await c.ok<{ items: unknown[] }>('GET', '/api/me/conversations')).items).toEqual([]);
  const conversation = await openConversation(b.page, a.name);
  const card = conversation.getByRole('article');
  await expect(card).toHaveCount(1);
  await expect(card).toContainText(event.title);
  await card.getByRole('button', { name: '이벤트 보기 ›', exact: true }).click();
  const board = b.page.getByRole('dialog', { name: ko.board.title, exact: true });
  await expect(row(board, event.id)).toHaveAttribute('data-focused', 'true');
  await board.getByRole('button', { name: ko.common.close, exact: true }).click();
  await openMessages(b.page, 0); await openConversation(b.page, a.name);
  await thread(b.page, a.name).getByRole('textbox', { name: ko.message.placeholder, exact: true }).fill('참가할게요');
  await thread(b.page, a.name).getByRole('button', { name: ko.message.send, exact: true }).click();
  await expect(thread(b.page, a.name)).toContainText('참가할게요');
  const edited = await (await pageApi(a.page, 'PUT', `/api/me/studio/gatherings/${event.id}`, { ...data, title: '고친 초대 모임', version: event.version })).json();
  await expect(card).toContainText('고친 초대 모임');
  await expect(card).toHaveCount(1);
  await pageApi(a.page, 'POST', `/api/me/studio/gatherings/${event.id}/cancel`, { version: edited.version });
  await expect(card).toContainText('취소됐어요');
  await expect(card).toHaveCount(1);
  const second = await createGatheringUi(a.page, { ...data, ...gatheringForm('하루 안의 두 번째', await gatheringNow(a.page) + 7_200_000), notifyFriends: true });
  expect(second.invitedCount).toBe(0);
  await expect(row(ownerEvents(a.page), second.gathering.id)).toContainText('친구 0명에게 쪽지로 알렸어요');
  const firstConversation = (await conversations(b.page)).items[0]!;
  const history = await b.page.request.get(`/api/me/conversations/${firstConversation.id}/messages`);
  expect(history.status()).toBe(200);
  expect((await history.json()).items.filter((message: { kind: string }) => message.kind === 'GATHERING_INVITE')).toEqual([expect.objectContaining({ gatheringId: event.id })]);
  expect(b.navigations()).toBe(0);
});

test('an open invited card reads fresh state after unfriend and after block', async ({ browser, baseURL }) => {
  const { owner } = await gatheringOwner(PREFIX);
  const me = await owner.ok<{ id: string; nickname: { name: string } }>('GET', '/api/me');
  const b = await person(browser, baseURL, '관계뒤열람', 'invite-history');
  await owner.ok('POST', '/api/friends/requests', { userId: b.id });
  await pageApi(b.page, 'POST', `/api/friends/requests/${me.id}/accept`);
  const { serverNow } = await owner.ok<{ serverNow: string }>('GET', '/api/me/studio/gatherings');
  const data = { ...gatheringForm('관계 변경 전 초대', Date.parse(serverNow) + 3_600_000), notifyFriends: true };
  const { gathering: event, invitedCount } = await owner.ok<{ gathering: { id: string; version: number }; invitedCount: number }>('POST', '/api/me/studio/gatherings', data);
  expect(invitedCount).toBe(1);
  await openMessages(b.page, 1);
  const card = (await openConversation(b.page, me.nickname.name)).getByRole('article');
  await expect(card).toContainText(data.title);
  const conversation = (await conversations(b.page)).items[0]!;
  await owner.ok('DELETE', `/api/friends/${b.id}`);
  const edited = await owner.ok<{ version: number }>('PUT', `/api/me/studio/gatherings/${event.id}`, { ...data, title: '친구 해제 뒤 새 제목', version: event.version });
  await expect(card).toContainText('친구 해제 뒤 새 제목');
  await expect(card).not.toContainText(data.title);
  await pageApi(b.page, 'PUT', `/api/me/blocks/${me.id}`);
  const blockedEdit = await owner.ok<{ version: number }>('PUT', `/api/me/studio/gatherings/${event.id}`, { ...data, title: '차단 뒤 다시 바뀐 제목', version: edited.version });
  await expect(card).toContainText('차단 뒤 다시 바뀐 제목');
  await expect(card).not.toContainText('친구 해제 뒤 새 제목');
  await owner.ok('POST', `/api/me/studio/gatherings/${event.id}/cancel`, { version: blockedEdit.version });
  await expect(card).toContainText('취소됐어요');
  await expect(card).toHaveCount(1);
  expect((await conversations(b.page)).items[0]!.id).toBe(conversation.id);
  const history = await b.page.request.get(`/api/me/conversations/${conversation.id}/messages`);
  expect(history.status()).toBe(200);
  expect((await history.json()).items.filter((message: { kind: string }) => message.kind === 'GATHERING_INVITE')).toEqual([expect.objectContaining({ gatheringId: event.id })]);
  expect(b.navigations()).toBe(0);
});

test('blocking an eligible never-invited friend excludes only them while a control friend receives one invite', async () => {
  const { owner } = await gatheringOwner(PREFIX);
  const me = await owner.ok<{ id: string }>('GET', '/api/me');
  const blocked = await ApiSession.onboarded('차단수신자', 'invite-blocked');
  const control = await ApiSession.onboarded('대조수신자', 'invite-control');
  const blockedMe = await blocked.ok<{ id: string }>('GET', '/api/me');
  const controlMe = await control.ok<{ id: string }>('GET', '/api/me');
  for (const [recipient, id] of [[blocked, blockedMe.id], [control, controlMe.id]] as const) {
    await recipient.ok('PUT', '/api/me/message-settings', { receive: 'EVERYONE' });
    await owner.ok('POST', '/api/friends/requests', { userId: id });
    await recipient.ok('POST', `/api/friends/requests/${me.id}/accept`);
    expect((await recipient.ok<{ items: unknown[] }>('GET', '/api/me/conversations')).items).toEqual([]);
  }
  const friends = () => owner.ok<components['schemas']['FriendsList']>('GET', '/api/friends');
  expect((await friends()).friends.map(friend => friend.user.userId)).toEqual(expect.arrayContaining([blockedMe.id, controlMe.id]));
  // Blocking itself removes friendship in this product (SocialService.blocked); there is no explicit unfriend.
  await blocked.ok('PUT', `/api/me/blocks/${me.id}`);
  expect(await blocked.ok('GET', '/api/me/blocks')).toEqual([expect.objectContaining({ userId: me.id })]);
  expect((await friends()).friends.map(friend => friend.user.userId)).toEqual([controlMe.id]);
  const { serverNow } = await owner.ok<{ serverNow: string }>('GET', '/api/me/studio/gatherings');
  const { gathering: event, invitedCount } = await owner.ok<{ gathering: { id: string }; invitedCount: number }>('POST', '/api/me/studio/gatherings', { ...gatheringForm('차단 정책 대조 초대', Date.parse(serverNow) + 3_600_000), notifyFriends: true });
  expect(invitedCount).toBe(1);
  expect((await blocked.ok<{ items: unknown[] }>('GET', '/api/me/conversations')).items).toEqual([]);
  const list = await control.ok<{ items: { id: string }[] }>('GET', '/api/me/conversations');
  expect(list.items).toHaveLength(1);
  const history = await control.ok<{ items: { kind: string; gatheringId?: string }[] }>('GET', `/api/me/conversations/${list.items[0]!.id}/messages`);
  expect(history.items.filter(message => message.kind === 'GATHERING_INVITE')).toEqual([expect.objectContaining({ gatheringId: event.id })]);
});

test('admin takedown redacts an open thread, conversation preview and inbox preview without reload', async ({ browser, baseURL }) => {
  const run = randomUUID().slice(0, 4), admin = await ApiSession.admin();
  const a = await person(browser, baseURL, `내림${run}`, 'redact-owner');
  const b = await person(browser, baseURL, `열람${run}`, 'redact-reader');
  await befriend(a, b);
  const room = await allocateGathering(a.page, admin, `${PREFIX}${run}`);
  await enterGatheringStudio(a.page, room); await computerEvents(a.page);
  const { gathering: event } = await createGatheringUi(a.page, { ...gatheringForm('숨겨야 하는 제목', await gatheringNow(a.page) + 3_600_000), notifyFriends: true });
  await openMessages(b.page, 1);
  const conversation = await openConversation(b.page, a.name);
  await expect(conversation.getByRole('article')).toContainText(event.title);
  await admin.ok('POST', `/api/admin/gatherings/${event.id}/takedown`, { version: event.version });
  await expect(conversation.getByRole('article')).toContainText('취소됐어요');
  await expect(messagesWindow(b.page)).not.toContainText(event.title);
  const list = await conversations(b.page);
  expect(JSON.stringify(list)).not.toContain(event.title);
  expect(JSON.stringify(list)).toContain('이벤트 초대');
  expect(JSON.stringify(await notifications(b.page))).not.toContain(event.title);
  const response = await b.page.request.get(`/api/me/conversations/${list.items[0]!.id}/messages`);
  expect(response.status()).toBe(200);
  expect((await response.json()).items).toEqual(expect.arrayContaining([expect.objectContaining({ kind: 'GATHERING_INVITE', body: '', gatheringId: event.id })]));
  expect(b.navigations()).toBe(0);
});
