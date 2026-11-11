import { http, isApiError, type components } from "../http";

import type {
  AdminReportPage,
  AdminStudio,
  AdminStudioApplication,
  ApproveResult,
  MyStudio,
  StudioInfo,
  MyStudioState,
} from "./types";

type Signal = { signal?: AbortSignal };

type DesignRequest = components["schemas"]["DesignRequest"];

export const studioApi = {
  setDesign: (design: DesignRequest["design"]) => http.put<components["schemas"]["DesignResponse"]>("/api/me/studio/design", { design }),
  uploadDoorPhoto: (png: Blob) => http.put<components["schemas"]["PhotoVersion"]>("/api/me/studio/door-photo", undefined, { binary: png }),
  deleteDoorPhoto: () => http.delete<void>("/api/me/studio/door-photo"),
  setDoorPlate: (color: MyStudio["plateColor"]) => http.put<MyStudio>("/api/me/studio/door-plate", { color }),
  setDoorIntro: (intro: string) => http.put<MyStudio>("/api/me/studio/door-intro", { intro }),
  regulars: ({ signal }: Signal = {}) => http.get<components["schemas"]["StudioRegulars"]>("/api/me/studio/regulars", { signal }),
  addRegular: (body: components["schemas"]["StudioRegularRequest"]) => http.post<components["schemas"]["StudioRegulars"]>("/api/me/studio/regulars", body),
  removeRegular: (id: string) => http.delete<void>(`/api/me/studio/regulars/${encodeURIComponent(id)}`),
  info: (id: string, { signal }: Signal = {}) => http.get<StudioInfo>(`/api/studios/${encodeURIComponent(id)}`, { signal }),
  /** `GET /api/me/studio`. */
  me: ({ signal }: Signal = {}) => http.get<MyStudioState>("/api/me/studio", { signal }),
  /** `POST /api/studio-applications` → 201 `{id}`. */
  apply: (body: { name: string; intro: string }) => http.post<{ id: string }>("/api/studio-applications", body),
  /** `POST /api/me/studio/notices/{id}/ack` → 204. */
  ackNotice: (id: string) => http.post(`/api/me/studio/notices/${encodeURIComponent(id)}/ack`),
  /** `PUT /api/me/studio/name` → the studio. */
  rename: (name: string) => http.put<MyStudio>("/api/me/studio/name", { name }),
  /** `PUT /api/me/studio/lock` → 204 (sets or changes the password). */
  lock: (password: string) => http.put<void>("/api/me/studio/lock", { password }),
  /** `DELETE /api/me/studio/lock` → 204. */
  unlock: () => http.delete("/api/me/studio/lock"),
  /** `POST /api/me/studio/return` → 204. */
  giveBack: () => http.post("/api/me/studio/return"),
};

export const adminStudioApi = {
  setDesign: (id: string, design: DesignRequest["design"]) => http.put<components["schemas"]["DesignResponse"]>(`/api/admin/studios/${encodeURIComponent(id)}/design`, { design }),
  /** `GET /api/admin/studio-applications`: pending, oldest first. */
  applications: ({ signal }: Signal = {}) =>
    http.get<AdminStudioApplication[]>("/api/admin/studio-applications", { signal }),
  approve: (id: string) =>
    http.post<ApproveResult>(`/api/admin/studio-applications/${encodeURIComponent(id)}/approve`),
  reject: (id: string, reason: string) =>
    http.post(`/api/admin/studio-applications/${encodeURIComponent(id)}/reject`, { reason }),
  /** `GET /api/admin/studios`: allocated and public studios. */
  studios: ({ signal }: Signal = {}) => http.get<AdminStudio[]>("/api/admin/studios", { signal }),
  removeDoorPhoto: (id: string) => http.delete(`/api/admin/studios/${encodeURIComponent(id)}/door-photo`),
  revoke: (id: string, reason: string) =>
    http.post(`/api/admin/studios/${encodeURIComponent(id)}/revoke`, { reason }),
  /**
   * M3 `GET /api/admin/reports?cursor=&limit=`. `null` when the endpoint answers 404 (the server's
   * `loft.features.voice` is off), so the reports tab shows a placeholder only then.
   */
  reports: async ({ cursor, limit = 20, signal }: Signal & { cursor?: string | null; limit?: number } = {}) => {
    const query = new URLSearchParams({ limit: String(limit) });
    if (cursor) query.set("cursor", cursor);
    try {
      return await http.get<AdminReportPage>(`/api/admin/reports?${query.toString()}`, { signal });
    } catch (error) {
      if (isApiError(error, 404)) return null;
      throw error;
    }
  },
};
