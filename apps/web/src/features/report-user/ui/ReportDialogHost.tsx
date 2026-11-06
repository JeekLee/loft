import { useStore } from "zustand";

import { features } from "@/shared/config/features";

import { closeReport, reportStore } from "../model/report-store";
import { ReportDialog } from "./ReportDialog";

/** The one place the report dialog is mounted (the home page), keyed by the target so a new report starts empty. */
export function ReportDialogHost() {
  const target = useStore(reportStore, (s) => s.target);
  if (target === null || (target.kind === "DOOR_PHOTO" && !features.studioManagement)) return null;
  return <ReportDialog key={target.kind === "DOOR_PHOTO" ? `${target.studioId}:${target.photoVersion}` : target.userId} target={target} onClose={closeReport} />;
}
