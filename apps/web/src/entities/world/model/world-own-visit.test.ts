import { StudioKind, type ClientMessage } from '@loft/protocol';
import { expect, it, vi } from 'vitest';
import { worldMessages as m } from '@/shared/api/mocks';
import { createWorld, isInsideOwnStudio, ENTRY_TIMEOUT_MS } from './world';

function setup() {
  const sent: ClientMessage[] = [];
  let timeout = () => {};
  const world = createWorld({ now: () => 0, schedule: fn => { timeout = fn; return () => {}; } });
  world.connected(message => sent.push(message));
  world.receive(m.snapshot({ selfUserId: 'me', seq: 1, presences: [{ userId: 'me' }] }));
  sent.length = 0;
  return { world, sent, timeout: () => timeout() };
}
it('visits own studio without a target, tracks pending and requested, and hides the action inside', () => {
  const { world, sent } = setup();
  const listener = vi.fn(); world.onStudioEntered(listener);
  expect(isInsideOwnStudio(world.store.getState())).toBe(false);
  expect(world.visitOwnStudio()).toBe(true);
  expect(world.visitOwnStudio()).toBe(false);
  expect(sent.at(-1)?.body).toMatchObject({ case: 'visitOwnStudio', value: {} });
  expect(world.store.getState().entry).toMatchObject({ ownVisit: true, pending: true });
  world.receive(m.studioEntered({ studio: { studioId: 'own', ownerUserId: 'me', kind: StudioKind.ALLOCATED }, selfUserId: 'me', seq: 1, presences: [{ userId: 'me' }] }));
  expect(listener).toHaveBeenLastCalledWith(false, true);
  expect(world.store.getState().entry).toBeNull();
  expect(isInsideOwnStudio(world.store.getState())).toBe(true);
  expect(world.visitOwnStudio()).toBe(false);
  world.disconnected(); world.connected(message => sent.push(message));
  world.receive(m.studioEntered({ studio: { studioId: 'own', ownerUserId: 'me', kind: StudioKind.ALLOCATED }, selfUserId: 'me', seq: 1, presences: [{ userId: 'me' }] }));
  expect(listener).toHaveBeenLastCalledWith(false, false);
  world.dispose();
});
it.each(['STU-005', 'STU-001', 'STU-024', 'WLD-004', 'COM-503'])('ends own entry on %s without moving', code => {
  const { world } = setup(); const floor = world.store.getState().floor;
  world.visitOwnStudio(); world.receive(m.error(code));
  expect(world.store.getState().entry).toBeNull();
  expect(world.store.getState().notice?.code).toBe(code);
  expect(world.store.getState().floor).toEqual(floor); world.dispose();
});
it('times out and refuses offline sends', () => {
  const { world, timeout } = setup();
  expect(ENTRY_TIMEOUT_MS).toBe(10000);
  world.visitOwnStudio(); timeout();
  expect(world.store.getState().entry).toBeNull();
  expect(world.store.getState().notice?.code).toBe('COM-503');
  world.disconnected(); expect(world.visitOwnStudio()).toBe(false); world.dispose();
});
it('forgets an in-flight own visit on disconnect and never resends it on resume', () => {
  const { world, sent, timeout } = setup();
  const listener = vi.fn(); world.onStudioEntered(listener);
  world.visitOwnStudio();
  world.disconnected();
  expect(world.store.getState().entry).toBeNull();
  world.connected(message => sent.push(message));
  timeout();
  world.receive(m.studioEntered({ studio: { studioId: 'own', ownerUserId: 'me', kind: StudioKind.ALLOCATED }, selfUserId: 'me', seq: 1, presences: [{ userId: 'me' }] }));
  expect(sent.filter(message => message.body.case === 'visitOwnStudio')).toHaveLength(1);
  expect(listener).toHaveBeenCalledWith(false, false);
  expect(world.store.getState().notice?.code).not.toBe('COM-503');
  world.dispose();
});
