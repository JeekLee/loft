import { ClientMessageSchema, ServerMessageSchema, fromBinary } from '@loft/protocol';
import { randomUUID } from 'node:crypto';
import { ApiSession, approveByName } from './live-client';
import { expect, type Page, type Locator } from '@playwright/test';
import type { components } from '../../src/shared/api/http/schema';
import ko from '../../src/shared/lib/i18n/ko.json' with { type: 'json' };
import { selectComputerTab } from '../computer-navigation';
import { clickMap, mapView, pageApi } from './world-page';
import type { Allocation } from './live-client';
import { resultCard } from './notifications-page';

/** Real owner and venue, isolated by account and studio name for every scenario. */
export async function gatheringOwner(prefix: string) {
  const admin = await ApiSession.admin();
  const owner = await ApiSession.onboarded('이벤트주인', 'gathering-owner');
  const name = `${prefix}${randomUUID().slice(0, 8)}`;
  await owner.ok('POST', '/api/studio-applications', { name, intro: '' });
  const room = await approveByName(admin, name);
  return { owner, admin, room };
}

/** The product form's KST minute precision, with a one-hour duration. */
export function gatheringForm(title: string, now: number) {
  const kst = new Date(now + 9 * 3_600_000).toISOString();
  const end = new Date(now + 10 * 3_600_000).toISOString();
  return { title, kind: 'MEETUP', description: '', date: kst.slice(0, 10), start: kst.slice(11, 16), end: end.slice(11, 16), notifyFriends: false, clientId: randomUUID() };
}

export type Gathering = components['schemas']['GatheringItem'];
export type Form = ReturnType<typeof gatheringForm>;
export const PREFIX = 'E2E M23 L ';
export const row = (surface: Page | Locator, id: string) => surface.locator(`[data-gathering-id="${id}"]`);
export const ownerEvents = (page: Page) => page.getByRole('dialog', { name: ko.computer.manageTitle, exact: true });
export const eventForm = (page: Page, edit = false) => page.getByRole('dialog', { name: edit ? ko.gathering.editTitle : ko.gathering.createTitle, exact: true });
export async function gatheringNow(page: Page) {
  const r = await page.request.get('/api/me/studio/gatherings');
  expect(r.status()).toBe(200);
  return Date.parse((await r.json() as { serverNow: string }).serverNow);
}
export async function advanceGatherings(admin: ApiSession, advanceMs: number) {
  return admin.ok<{ serverNow: string }>('POST', '/api/admin/e2e/gathering-clock', { advanceMs, reset: false });
}
export async function resetGatherings(admin: ApiSession) {
  return admin.ok<{ serverNow: string }>('POST', '/api/admin/e2e/gathering-clock', { reset: true, advanceMs: 0 });
}
/** Begin early in a server minute so a current-minute form never races a real minute rollover. */
export async function prepareGatherings(admin: ApiSession) {
  const { serverNow } = await resetGatherings(admin);
  await advanceGatherings(admin, 60_000 - Date.parse(serverNow) % 60_000 + 1_000);
}
export async function allocateGathering(page: Page, admin: ApiSession, name: string, intro = '') {
  await pageApi(page, 'POST', '/api/studio-applications', { name, intro });
  return approveByName(admin, name);
}
export async function enterGatheringStudio(page: Page, room: Allocation) {
  // Reuse the real approval card's VisitOwnStudio setup path; easel cases separately exercise door interaction.
  await expect(resultCard(page)).toContainText(`${room.floor}층 ${room.slot}호`);
  await resultCard(page).getByRole('button', { name: ko.notification.visit, exact: true }).click();
  await expect.poll(async () => (await mapView(page))?.mapId).toBe('studio');
}
export async function computerEvents(page: Page) {
  await clickMap(page, 126, 65);
  await expect(ownerEvents(page)).toBeVisible();
  await selectComputerTab(ownerEvents(page), 'gatherings');
  await expect(ownerEvents(page).getByRole('button', { name: ko.gathering.create, exact: true })).toBeVisible();
  return ownerEvents(page);
}
export async function boardEvents(page: Page) {
  await clickMap(page, 176, 40);
  const board = page.getByRole('dialog', { name: ko.board.title, exact: true });
  await expect(board).toBeVisible();
  await board.getByRole('tab', { name: /^이벤트/u }).click();
  return board;
}
export async function fillGathering(page: Page, data: Form, edit = false) {
  const form = eventForm(page, edit);
  await expect(form).toBeVisible();
  await form.getByText(ko.gathering.kinds[data.kind as keyof typeof ko.gathering.kinds], { exact: true }).click();
  for (const [field, label] of [['title', ko.gathering.title], ['description', ko.gathering.description], ['date', ko.gathering.date], ['start', ko.gathering.start], ['end', ko.gathering.end]] as const) {
    // LIVE start/date are read-only, preserving the server's original start.
    if (edit && (field === 'date' || field === 'start')) continue;
    await form.getByLabel(label, { exact: true }).fill(data[field]);
  }
  if (!edit && data.notifyFriends) await form.getByRole('checkbox', { name: /친구들에게 쪽지로 알리기/u }).check();
  return form;
}
export async function createGatheringUi(page: Page, data: Form) {
  await ownerEvents(page).getByRole('button', { name: ko.gathering.create, exact: true }).click();
  const form = await fillGathering(page, data);
  if (!data.notifyFriends) await expect(form.getByRole('checkbox', { name: /친구들에게 쪽지로 알리기/u })).not.toBeChecked();
  const response = page.waitForResponse(r => new URL(r.url()).pathname === '/api/me/studio/gatherings' && r.request().method() === 'POST');
  await form.getByRole('button', { name: ko.gathering.submit, exact: true }).click();
  const saved = await response;
  expect(saved.status(), await saved.text()).toBe(201);
  await expect(form).toHaveCount(0);
  return (await saved.json() as { gathering: Gathering; invitedCount: number });
}
export async function createGatheringApi(page: Page, data: Form) {
  return await (await pageApi(page, 'POST', '/api/me/studio/gatherings', data)).json() as { gathering: Gathering; invitedCount: number };
}
export async function editGatheringUi(page: Page, item: Gathering, data: Form) {
  await row(ownerEvents(page), item.id).getByRole('button', { name: ko.gathering.edit, exact: true }).click();
  const form = await fillGathering(page, data, true);
  await expect(form.getByLabel(ko.gathering.start, { exact: true })).toHaveAttribute('readonly', '');
  const response = page.waitForResponse(r => new URL(r.url()).pathname.endsWith(`/gatherings/${item.id}`) && r.request().method() === 'PUT');
  await form.getByRole('button', { name: ko.gathering.save, exact: true }).click();
  expect((await response).status()).toBe(200);
  await expect(form).toHaveCount(0);
}
export async function gatheringAction(page: Page, id: string, action: 'cancel' | 'end') {
  const name = action === 'end' ? ko.gathering.endAction : ko.gathering.cancelAction;
  await row(ownerEvents(page), id).getByRole('button', { name, exact: true }).click();
  const dialog = page.getByRole('dialog', { name: ko.gathering.confirmTitle[action], exact: true });
  await dialog.getByRole('button', { name, exact: true }).click();
  await expect(dialog).toHaveCount(0);
}

/** Names and public target IDs only; passwords and other message bodies never enter this journal. */
export function recordGatheringTraffic(page: Page, traffic: { direction: 'sent' | 'received'; kind: string; target?: string }[] = []) {
  page.on('websocket', socket => {
    if (new URL(socket.url()).pathname !== '/ws') return;
    socket.on('framesent', ({ payload }) => {
      if (typeof payload === 'string') return;
      const { body } = fromBinary(ClientMessageSchema, new Uint8Array(payload));
      traffic.push({ direction: 'sent', kind: body.case ?? 'unknown', target: body.case === 'visitGatheringStudio' ? body.value.gatheringId : undefined });
    });
    socket.on('framereceived', ({ payload }) => {
      if (typeof payload === 'string') return;
      const { body } = fromBinary(ServerMessageSchema, new Uint8Array(payload));
      traffic.push({ direction: 'received', kind: body.case ?? 'unknown', target: body.case === 'studioEntered' ? body.value.studio?.studioId : undefined });
    });
  });
  return traffic;
}
