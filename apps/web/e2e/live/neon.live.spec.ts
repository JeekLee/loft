import { randomUUID } from 'node:crypto';
import { NeonSign } from '@loft/protocol';
import { expect, test } from './support/diagnostics';
import { ApiSession, revokeAllNamed } from './live-client';
import { person } from './messages-page';
import { closeOpened, queueUpload, uploadFrom } from './playback-page';
import { queuePerform, uploadPerform } from './perform-page';
import { clickDoor, mapView, rideTo } from './world-page';
import { reloadWorld } from '../support';
import { allocateGathering, enterGatheringStudio, PREFIX } from './gathering-page';
import { expectNeon, publishedSigns, skipTrack } from './neon-page';

test.afterEach(async () => { await closeOpened(); await revokeAllNamed(await ApiSession.admin(), PREFIX); });

// Independent accounts and map journeys run concurrently; real playback, debounce and all assertions stay ordered.

test('real playback publishes the LISTEN to LIVE to empty OFF sequence', async ({ browser, baseURL }) => {
  const admin = await ApiSession.admin(), run = randomUUID().slice(0, 4);
  const [a, b] = await Promise.all([
    person(browser, baseURL, `재생${run}`, 'neon-owner'),
    person(browser, baseURL, `복도${run}`, 'neon-watcher'),
  ]);
  const room = await allocateGathering(a.page, admin, `${PREFIX}${run}`);
  await Promise.all([enterGatheringStudio(a.page, room), rideTo(b.page, room.floor)]);
  const normal = await uploadFrom(a.page, '일반 음원', 45);
  const first = await queueUpload(a.page, room.studioId, normal.id);
  await expectNeon(b.page, room.studioId, 'LISTEN');
  expect(publishedSigns(b.wire, room.studioId)).toEqual([NeonSign.LISTEN]);
  const perform = await uploadPerform(a.page, 18);
  const live = await queuePerform(a.page, perform.id, true, room.studioId);
  await skipTrack(a.page, room.studioId, first.id);
  await expectNeon(b.page, room.studioId, 'LIVE');
  await skipTrack(a.page, room.studioId, live.id);
  await clickDoor(a.page, { target: 'exit' });
  await expect.poll(async () => (await mapView(a.page))?.mapId).toBe('floor-template');
  await expectNeon(b.page, room.studioId, null);
  expect(publishedSigns(b.wire, room.studioId)).toEqual([NeonSign.LISTEN, NeonSign.LIVE, NeonSign.OFF]);
  const emptyPlayback = await a.page.request.get(`/api/studios/${room.studioId}/playback`);
  expect(emptyPlayback.status()).toBe(200);
  expect(await emptyPlayback.json()).toMatchObject({ nowPlaying: null });
});

test('public studio neon is visible in the hall and survives a floor snapshot', async ({ browser, baseURL }) => {
  const run = randomUUID().slice(0, 4);
  const [a, b] = await Promise.all([
    person(browser, baseURL, `공개${run}`, 'neon-public'),
    person(browser, baseURL, `홀${run}`, 'neon-hall'),
  ]);
  await clickDoor(a.page, { target: 'public-studio:1' });
  await expect.poll(async () => (await mapView(a.page))?.mapId).toBe('studio');
  const upload = await uploadFrom(a.page, '공개 작업실 음원', 45);
  const item = await queueUpload(a.page, 'public-1', upload.id);
  try {
    await expectNeon(b.page, 'public-1', 'LISTEN');
    const from = b.wire.length;
    await reloadWorld(b.page, { mapId: 'hall-1f', self: b.id });
    await expectNeon(b.page, 'public-1', 'LISTEN');
    expect(b.wire.slice(from).some(f => f.body.case === 'snapshot' && f.body.value.neons.some(n => n.studioId === 'public-1' && n.sign === NeonSign.LISTEN))).toBe(true);
  } finally {
    await skipTrack(a.page, 'public-1', item.id);
  }
});

test('quick real perform start and stop publishes only settled OFF and never LIVE', async ({ browser, baseURL }) => {
  const admin = await ApiSession.admin(), run = randomUUID().slice(0, 4);
  const [a, b] = await Promise.all([
    person(browser, baseURL, `빠름${run}`, 'neon-rapid-owner'),
    person(browser, baseURL, `관찰${run}`, 'neon-rapid-watcher'),
  ]);
  const room = await allocateGathering(a.page, admin, `${PREFIX}${run}`);
  await Promise.all([enterGatheringStudio(a.page, room), rideTo(b.page, room.floor)]);
  const normal = await uploadFrom(a.page, '디바운스 일반 음원', 45);
  const perform = await uploadPerform(a.page, 18);
  // Establish LISTEN, then immediately start and stop a real perform item. Await the published OFF as the
  // causal debounce barrier; every earlier publish is already in this floor-scoped sequenced wire journal.
  const backing = await queueUpload(a.page, room.studioId, normal.id);
  await expectNeon(b.page, room.studioId, 'LISTEN');
  const rapid = await queuePerform(a.page, perform.id, true, room.studioId);
  const from = b.wire.length;
  await skipTrack(a.page, room.studioId, backing.id);
  await skipTrack(a.page, room.studioId, rapid.id);
  await expectNeon(b.page, room.studioId, null);
  expect(publishedSigns(b.wire.slice(from), room.studioId)).toEqual([NeonSign.OFF]);
});

test('allocated corridor reload snapshots carry the current LISTEN sign', async ({ browser, baseURL }) => {
  const admin = await ApiSession.admin(), run = randomUUID().slice(0, 4);
  const [a, b] = await Promise.all([
    person(browser, baseURL, `재접${run}`, 'neon-snapshot-owner'),
    person(browser, baseURL, `스냅${run}`, 'neon-snapshot-watcher'),
  ]);
  const room = await allocateGathering(a.page, admin, `${PREFIX}${run}`);
  await Promise.all([enterGatheringStudio(a.page, room), rideTo(b.page, room.floor)]);
  const upload = await uploadFrom(a.page, '복도 스냅샷 음원', 45);
  const item = await queueUpload(a.page, room.studioId, upload.id);
  try {
    await expectNeon(b.page, room.studioId, 'LISTEN');
    const from = b.wire.length;
    await reloadWorld(b.page, { mapId: 'floor-template', self: b.id });
    await expectNeon(b.page, room.studioId, 'LISTEN');
    expect(b.wire.slice(from).some(f => f.body.case === 'snapshot' && f.body.value.neons.some(n => n.studioId === room.studioId && n.sign === NeonSign.LISTEN))).toBe(true);
  } finally { await skipTrack(a.page, room.studioId, item.id); }
});
