import { type ClientMessage } from '@loft/protocol';
import { expect, it, vi } from 'vitest';
import { worldMessages as m } from '@/shared/api/mocks';
import { createWorld } from './world';
const flags = vi.hoisted(() => ({ studioEvents: true }));
vi.mock('@/shared/config/features', () => ({ features: flags }));
it('visits a gathering once and clears in-flight state on GTH refusal, offline, timeout, and flag-off', () => {
  const sent: ClientMessage[] = []; let timeout = () => {};
  const world = createWorld({ now: () => 0, schedule: callback => { timeout = callback; return () => {}; } });
  world.connected(message => sent.push(message));
  world.receive(m.snapshot({ selfUserId: 'me', seq: 1, presences: [{ userId: 'me' }] }));
  expect(world.visitGatheringStudio('g')).toBe(true); expect(world.visitGatheringStudio('g')).toBe(false);
  expect(sent.at(-1)?.body).toMatchObject({ case: 'visitGatheringStudio', value: { gatheringId: 'g' } });
  world.receive(m.error('GTH-016')); expect(world.store.getState().entry).toBeNull();
  expect(world.store.getState().notice?.code).toBe('GTH-016');
  world.visitGatheringStudio('g'); timeout(); expect(world.store.getState().entry).toBeNull();
  flags.studioEvents = false; expect(world.visitGatheringStudio('g')).toBe(false); flags.studioEvents = true;
  world.disconnected(); expect(world.visitGatheringStudio('g')).toBe(false); world.dispose();
});

it('completes a cross-floor visit and announces a requested visit to the shell', () => {
  const world = createWorld({ now: () => 0 });
  world.connected(() => {}); world.receive(m.snapshot({ selfUserId: 'me', seq: 1, presences: [{ userId: 'me' }] }));
  const listener = vi.fn(); world.onStudioEntered(listener);
  world.visitGatheringStudio('g');
  world.receive(m.studioEntered({ studio: { studioId: 'target' }, selfUserId: 'me', seq: 1, presences: [{ userId: 'me' }] }));
  expect(world.store.getState().entry).toBeNull();
  expect(world.store.getState().studio?.studioId).toBe('target');
  expect(listener).toHaveBeenCalledWith(true, true); world.dispose();
});
