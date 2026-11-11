import { http, HttpResponse } from 'msw';

import type { components } from '../http';

type Item = components['schemas']['AnnouncementItem'];
type Create = components['schemas']['AnnouncementCreateRequest'];
/** Stateful management contract fake; dates are supplied by the test to keep time deterministic. */
export function createStudioAnnouncementMock(options: { studioId?: string; items?: Item[]; publicStudios?: { studioId: string; name: string }[]; today?: string } = {}) {
  const id = options.studioId ?? 'studio-1';
  const today = options.today ?? '2026-11-11';
  const studios = new Map<string, Item[]>([[id, structuredClone(options.items ?? [])]]);
  const get = (studioId: string) => { if (!studios.has(studioId)) studios.set(studioId, []); return studios.get(studioId)!; };
  const fail = (code: string, status = 409) => HttpResponse.json({ code }, { status });
  let serial = 0;
  const bases = [{ path: '/api/me/studio/announcements', studio: () => id }, { path: '/api/admin/studios/:studioId/announcements', studio: (params: Record<string, unknown>) => String(params.studioId) }];
  const state = (body: Create): Item['state'] => body.startDate > today ? 'SCHEDULED' : body.endDate !== null && body.endDate < today ? 'ENDED' : 'ACTIVE';
  const handlers = bases.flatMap(({ path, studio }) => [
    http.get(path, ({ params }) => { const all = get(studio(params)); return HttpResponse.json({ items: all.filter(item => item.state !== 'ENDED'), ended: all.filter(item => item.state === 'ENDED') }); }),
    http.post(path, async ({ request, params }) => {
      const items = get(studio(params)), body = await request.json() as Create;
      if (items.filter(item => item.state !== 'ENDED').length >= 10) return fail('STU-033');
      const item: Item = { ...body, id: `announcement-${++serial}`, version: 0, state: state(body), endedAt: null };
      items.unshift(item); return HttpResponse.json(item, { status: 201 });
    }),
    http.put(`${path}/:id`, async ({ request, params }) => {
      const items = get(studio(params)), index = items.findIndex(item => item.id === params.id);
      if (index < 0) return fail('STU-038', 404);
      const body = await request.json() as Create & { version: number };
      if (body.version !== items[index]!.version) return fail('STU-039');
      const item = { ...items[index]!, ...body, version: body.version + 1, state: state(body), endedAt: null };
      items[index] = item; return HttpResponse.json(item);
    }),
    http.post(`${path}/:id/take-down`, async ({ request, params }) => {
      const item = get(studio(params)).find(item => item.id === params.id);
      if (!item) return fail('STU-038', 404);
      const body = await request.json() as { version: number };
      if (body.version !== item.version) return fail('STU-039');
      item.version++; item.state = 'ENDED'; item.endedAt = `${today}T03:00:00Z`; return HttpResponse.json(item);
    }),
  ]);
  handlers.push(http.get('/api/admin/studio-announcements', () => HttpResponse.json((options.publicStudios ?? []).map(studio => ({ ...studio, activeCount: get(studio.studioId).filter(item => item.state === 'ACTIVE').length })))));
  return { handlers, get };
}

/** Visitor read shared by dev and hermetic component fixtures; caller controls live changes. */
export function createStudioAnnouncementVisitorMock(initial: components['schemas']['AnnouncementVisitor'] = { revision: 0, items: [], nextChangeAt: null }) {
  const state = { ...initial };
  return { state, handlers: [http.get('/api/studios/:studioId/announcements', () => HttpResponse.json(state))] };
}
