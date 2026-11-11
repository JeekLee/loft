import { isApiError } from "@/shared/api/http";
import { t } from "@/shared/lib/i18n";

export const studioDesigns = [
  { id: "default", mapId: "studio", moodKey: "studio.design.mood.default", seats: 3 },
  { id: "listening", mapId: "studio-listening", moodKey: "studio.design.mood.listening", seats: 4 },
  { id: "recording", mapId: "studio-recording", moodKey: "studio.design.mood.recording", seats: 4 },
  { id: "vinyl", mapId: "studio-vinyl", moodKey: "studio.design.mood.vinyl", seats: 6 },
  { id: "live", mapId: "studio-live", moodKey: "studio.design.mood.live", seats: 5 },
] as const;
export type StudioDesignId = (typeof studioDesigns)[number]["id"];
export const designThumbnail = (id: string) => `/assets/art/studio-designs/${id}.png`;
export const designErrorMessage = (error: unknown) => t(isApiError(error) && error.code === "STU-031" ? "studio.design.rate" : "studio.error.failed");
