import { createStore } from "zustand/vanilla";

import { features } from "@/shared/config/features";

import type { ReportTarget } from "../ui/ReportDialog";

/**
 * Who is being reported right now (review V7 I2): held here, not in the person's row, so the dialog — and what
 * was typed — survives the person leaving the floor, the row going away or the people drawer closing. The name
 * is a snapshot taken when the report started.
 */
export const reportStore = createStore<{ target: ReportTarget | null }>()(() => ({ target: null }));

export const openReport = (target: ReportTarget): void => reportStore.setState({ target: { ...target } });
export const closeReport = (): void => reportStore.setState({ target: null });

/** Door pill seam: studio metadata is resolved in the dialog when omitted. */
export const openReportDoorPhoto = (studioId: string, photoVersion: number): void => {
  if (features.studioManagement) openReport({ kind: "DOOR_PHOTO", studioId, photoVersion });
};
