import { http } from '@/shared/api/http';

import type { StudioAnnouncement, AnnouncementManagement, AnnouncementVisitor, AnnouncementSummary, AnnouncementCreate, AnnouncementEdit } from './types';

type Signal = { signal?: AbortSignal };
export const announcementKeys = {
  visitor: (studioId: string) => ['studio', studioId, 'announcements'] as const,
  owner: ['me', 'studio', 'announcements'] as const,
  admin: (studioId: string) => ['admin', 'studio', studioId, 'announcements'] as const,
  summaries: ['admin', 'studio-announcements'] as const,
};
function managementApi(base: string) {
  return {
    list: ({ signal }: Signal = {}) => http.get<AnnouncementManagement>(base, { signal }),
    create: (body: AnnouncementCreate) => http.post<StudioAnnouncement>(base, body),
    edit: (id: string, body: AnnouncementEdit) => http.put<StudioAnnouncement>(`${base}/${encodeURIComponent(id)}`, body),
    takeDown: (id: string, version: number) => http.post<StudioAnnouncement>(`${base}/${encodeURIComponent(id)}/take-down`, { version }),
  };
}
export const ownerAnnouncementApi = managementApi('/api/me/studio/announcements');
export const adminAnnouncementApi = (studioId: string) => managementApi(`/api/admin/studios/${encodeURIComponent(studioId)}/announcements`);
export const visitorAnnouncementApi = {
  list: (studioId: string, { signal }: Signal = {}) => http.get<AnnouncementVisitor>(`/api/studios/${encodeURIComponent(studioId)}/announcements`, { signal }),
  summaries: ({ signal }: Signal = {}) => http.get<AnnouncementSummary[]>('/api/admin/studio-announcements', { signal }),
};
