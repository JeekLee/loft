import { http, type components } from '@/shared/api/http';
export type Easel = components['schemas']['StudioEasel'];
export const easelKey = (id: string) => ['studio-easel', id] as const;
export const readEasel = (id: string, signal: AbortSignal) => http.get<Easel>(`/api/studios/${encodeURIComponent(id)}/easel`, { signal });
