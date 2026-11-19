import { http } from '@/shared/api/http';
import type { Gathering, GatheringCreate, GatheringEdit, GatheringPage, GatheringVenueCounts, GatheringDetail } from './types';
export const gatheringKeys = {
  all: ['gatherings'] as const,
  studio: (id: string) => ['gatherings', 'studio', id] as const,
  detail: (id: string) => ['gathering', id] as const,
  owner: ['me', 'studio', 'gatherings'] as const,
  admin: (venue: string) => ['admin', 'gatherings', venue] as const,
  venues: ['admin', 'gatherings', 'venues'] as const,
  counts: ['admin', 'gatherings', 'counts'] as const,
  moderation: (id: string) => ['admin', 'gatherings', 'studio', id] as const,
};
const encoded = encodeURIComponent;
export function gatheringManagementApi(venue?: string, studioId?: string) {
  const base = venue !== undefined || studioId !== undefined ? '/api/admin/gatherings' : '/api/me/studio/gatherings';
  const suffix = venue !== undefined ? `?venue=${encoded(venue)}` : '';
  return {
    list: (signal?: AbortSignal) => http.get<GatheringPage>(studioId !== undefined ? `/api/admin/studios/${encoded(studioId)}/gatherings` : `${base}${suffix}`, { signal }),
    past: (signal?: AbortSignal) => http.get<GatheringPage>(`${base}/past${suffix}`, { signal }),
    create: (body: GatheringCreate) => http.post<{ gathering: Gathering; invitedCount: number }>(`${base}${suffix}`, body),
    edit: (id: string, body: GatheringEdit) => http.put<Gathering>(`${base}/${encoded(id)}`, body),
    action: (id: string, version: number, action: 'cancel' | 'end' | 'takedown') => http.post<Gathering>(`${base}/${encoded(id)}/${action}`, { version }),
  };
}
export const gatheringApi = {
  list: (signal?: AbortSignal) => http.get<GatheringPage>('/api/gatherings', { signal }),
  studio: (id: string, signal?: AbortSignal) => http.get<GatheringPage>(`/api/studios/${encoded(id)}/gatherings`, { signal }),
  detail: (id: string, signal?: AbortSignal) => http.get<GatheringDetail>(`/api/gatherings/${encoded(id)}`, { signal }),
  venues: (signal?: AbortSignal) => http.get<GatheringVenueCounts>('/api/admin/gatherings/venues', { signal }),
  counts: (signal?: AbortSignal) => http.get<Record<string, number>>('/api/admin/gatherings/counts', { signal }),
};
