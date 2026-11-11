// @vitest-environment jsdom
import { afterEach, beforeEach, expect, it, vi } from 'vitest';
import { dismissalKey, readDismissed, saveDismissed, DISMISSED_STORAGE_KEY } from './dismissed';

beforeEach(() => { vi.useFakeTimers(); vi.setSystemTime(new Date('2026-11-11T12:00:00Z')); localStorage.clear(); });
afterEach(() => vi.useRealTimers());
it('dismisses only the shown id:version for seven days from close', () => {
  const key = dismissalKey({ id: 'a', version: 1 });
  saveDismissed([key]);
  expect(readDismissed()[key]).toBe(Date.now() + 7 * 86400000);
  expect(readDismissed()[dismissalKey({ id: 'a', version: 2 })]).toBeUndefined();
  vi.advanceTimersByTime(7 * 86400000);
  expect(readDismissed()).toEqual({});
  expect(JSON.parse(localStorage.getItem(DISMISSED_STORAGE_KEY)!)).toEqual({});
});
it('keeps the newest 200 entries and discards malformed and expired values', () => {
  localStorage.setItem(DISMISSED_STORAGE_KEY, JSON.stringify({ expired: Date.now(), invalid: 'later', ...Object.fromEntries(Array.from({ length: 205 }, (_, i) => [`a:${i}`, Date.now() + i + 1])) }));
  const read = readDismissed();
  expect(Object.keys(read)).toHaveLength(200);
  expect(read['a:4']).toBeUndefined();
  expect(read['a:204']).toBeDefined();
});
it('treats blocked reads, writes and storage access as nothing dismissed', () => {
  const throwing = { getItem: () => { throw new Error('blocked'); }, setItem: () => { throw new Error('blocked'); } };
  expect(readDismissed(() => throwing)).toEqual({});
  expect(() => saveDismissed(['a:1'], () => throwing)).not.toThrow();
  expect(readDismissed(() => { throw new Error('getter'); })).toEqual({});
  localStorage.setItem(DISMISSED_STORAGE_KEY, JSON.stringify({ 'a:1': Date.now() + 100 }));
  expect(readDismissed(() => ({ getItem: key => localStorage.getItem(key), setItem: throwing.setItem }))).toEqual({});
});
