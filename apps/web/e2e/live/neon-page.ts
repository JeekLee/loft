import type { ServerMessage } from '@loft/protocol';
import { expect, type Page } from '@playwright/test';
import { mapView } from '../support';
import { pageApi } from './world-page';

export const publishedSigns = (wire: readonly ServerMessage[], studioId: string) => wire.flatMap(f => f.body.case === 'studioNeonChanged' && f.body.value.neon?.studioId === studioId ? [f.body.value.neon.sign] : []);
export async function expectNeon(page: Page, studioId: string, text: 'LISTEN' | 'LIVE' | null) {
  await expect.poll(async () => (await mapView(page))?.neons.find(n => n.studioId === studioId)?.text ?? null).toBe(text);
}
export async function skipTrack(page: Page, studioId: string, itemId: string) {
  await pageApi(page, 'POST', `/api/studios/${studioId}/playback/skip`, { itemId });
}
