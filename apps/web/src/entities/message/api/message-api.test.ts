import { afterEach, expect, it, vi } from 'vitest';
import { http } from '@/shared/api/http';
import { messageApi } from './message-api';
afterEach(() => vi.restoreAllMocks());
it('normalizes unknown REST kinds to TEXT while preserving invitation ids, empty bodies and server previews', async () => {
  const items = [{ kind: 'GATHERING_INVITE', gatheringId: 'g', body: '' }, { kind: 'FUTURE', gatheringId: null, body: '미래 쪽지' }];
  const conversation = { lastMessage: { kind: 'GATHERING_INVITE', preview: '이벤트 초대' } };
  vi.spyOn(http, 'get').mockResolvedValue({ items, conversation });
  const result = await messageApi.thread('c');
  expect(result.items.map(item => [item.kind, item.gatheringId, item.body])).toEqual([['GATHERING_INVITE', 'g', ''], ['TEXT', null, '미래 쪽지']]);
  expect(result.conversation.lastMessage?.preview).toBe('이벤트 초대');
});
