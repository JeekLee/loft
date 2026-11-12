import { expect, it } from 'vitest';
import { ClientMessageSchema, create, fromBinary, toBinary } from '../src/index';
it('pins targetless VisitOwnStudio to client field 221', () => {
  const message = create(ClientMessageSchema, { body: { case: 'visitOwnStudio', value: {} } });
  const bytes = toBinary(ClientMessageSchema, message);
  expect(Array.from(bytes)).toEqual([0xea, 0x0d, 0]);
  expect(fromBinary(ClientMessageSchema, bytes)).toEqual(message);
});
