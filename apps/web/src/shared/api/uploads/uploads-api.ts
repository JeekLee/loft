import { http, sendForm } from "../http";

/**
 * `UploadDto` of the P2 contract: one mp3 in my library. Hand-written until P2's OpenAPI entries land in `schema.d.ts`
 * (`entities/upload` re-exports it as `Upload`).
 */
export type UploadDto = {
  id: string;
  title: string;
  durationMs: number;
  sizeBytes: number;
  hasCover: boolean;
  coverUrl: string | null;
  /** ISO instant. */
  createdAt: string;
};

/** `POST /api/uploads` parts: the mp3, and optionally a title (else ID3 / file name), and a cover. */
export type NewUpload = { file: File; title?: string; cover?: File };

/** `PATCH /api/uploads/{id}`: only the fields that change. */
export type UploadPatch = { title?: string };

export type UploadProgress = { onProgress?: (fraction: number) => void; signal?: AbortSignal };

const path = (id: string) => `/api/uploads/${encodeURIComponent(id)}`;

/**
 * M5 upload REST (P2): upload (multipart, with progress), edit, replace the cover, delete. Errors:
 * UPL-001…008 (UPL-002 is HTTP 413) and 429 `COM-429` (upload 10/h, edit 30/min).
 */
export const uploadsApi = {
  create: (upload: NewUpload, options: UploadProgress = {}) => {
    const form = new FormData();
    form.append("file", upload.file, upload.file.name);
    if (upload.title !== undefined) form.append("title", upload.title);
    if (upload.cover !== undefined) form.append("cover", upload.cover, upload.cover.name);
    return sendForm<UploadDto>("/api/uploads", form, options);
  },
  update: (id: string, patch: UploadPatch) => http.patch<UploadDto>(path(id), patch),
  replaceCover: (id: string, cover: File, options: UploadProgress = {}) => {
    const form = new FormData();
    form.append("cover", cover, cover.name);
    return sendForm<UploadDto>(`${path(id)}/cover`, form, { ...options, method: "PUT" });
  },
  remove: (id: string) => http.delete(path(id)),
};
