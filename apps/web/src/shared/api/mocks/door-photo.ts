import { http, HttpResponse } from "msw";

/** Deterministic opaque 20×20 PNG using SKY, ORANGE, BONE and LEAF_3 from the art palette. */
export const mockDoorPhotoPng = Uint8Array.from(atob("iVBORw0KGgoAAAANSUhEUgAAABQAAAAUCAIAAAAC64paAAAAUklEQVR4nGPMm/aMAQlM/BaGzH0btQCZ23RlDjKXiYECMEQ1M/7vsUHm4w8hhjt5VLN5iGpmfPPsDjIffwihpb8h6meKNLOQFEJo6W+I+pkizQChJx15jYZ0NAAAAABJRU5ErkJggg=="), c => c.charCodeAt(0));
export const doorPhotoMockHandler = http.get("*/api/studios/:id/door-photo", () =>
  new HttpResponse(mockDoorPhotoPng.slice().buffer, { headers: { "Content-Type": "image/png" } }));
