import { expect, type Page } from '@playwright/test';
import { mapView, walkTo, waitForPrompt, waitForCameraSettled, waitForOwnAvatar } from '../support';
import ko from '../../src/shared/lib/i18n/ko.json' with { type: 'json' };
import type { Allocation } from './live-client';
import { rideTo } from './world-page';

export async function openEasel(page: Page, room: Allocation, name: string, touch = false) {
  await rideTo(page, room.floor);
  await waitForOwnAvatar(page);
  await expect.poll(async () => (await mapView(page))?.easels.some(e => e.slot === room.slot)).toBe(true);
  const easel = (await mapView(page))!.easels.find(e => e.slot === room.slot)!;
  await walkTo(page, { x: easel.x, y: easel.y + 16 });
  await waitForPrompt(page, ko.world.map.boardPrompt);
  expect((await mapView(page))?.doorIntro).toBeNull();
  await waitForCameraSettled(page);
  if (touch) {
    const at = await page.evaluate(({ x, y }) => (globalThis as unknown as { __LOFT_E2E__: { mapToClient(x: number, y: number): { x: number; y: number } } }).__LOFT_E2E__.mapToClient(x, y), { x: easel.x, y: easel.y - 16 });
    await page.touchscreen.tap(at.x, at.y);
  } else await page.keyboard.press('e');
  const dialog = page.getByRole('dialog', { name, exact: true });
  await expect(dialog).toBeVisible();
  return dialog;
}

export async function doorE(page: Page, room: Allocation) {
  await waitForOwnAvatar(page);
  const view = await import('./world-page').then(({ mapView }) => mapView(page));
  const door = view!.doors.find(d => d.slot === room.slot)!;
  // Click a floor cell below the door; clicking the door itself would enter before E is tested.
  await walkTo(page, { x: door.x + door.width / 2, y: door.y + door.height + 16 });
  await page.keyboard.down('ArrowUp');
  try { await waitForPrompt(page, ko.world.map.openPrompt); } finally { await page.keyboard.up('ArrowUp'); }
  expect((await mapView(page))?.doorIntro).toBeNull();
  await page.keyboard.press('e');
  await expect.poll(async () => (await mapView(page))?.mapId).toBe('studio');
}
