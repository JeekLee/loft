import { useStore } from "zustand";

import { closeReport, reportStore } from "../model/report-store";
import { ReportDialog } from "./ReportDialog";

/** The one place the report dialog is mounted (the home page), keyed by the target so a new report starts empty. */
export function ReportDialogHost() {
  const target = useStore(reportStore, (s) => s.target);
  if (target === null) return null;
  return <ReportDialog key={target.kind === "DOOR_PHOTO" ? `${target.studioId}:${target.photoVersion}` : target.kind === "MESSAGE" ? `message:${target.messageId}` : target.userId} target={target} onClose={closeReport} />;
}
