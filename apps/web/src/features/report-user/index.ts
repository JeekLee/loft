// M3 V7: the 신고 dialog (POST /api/reports). The people tab's ⋯ menu calls `openReport`; the home page mounts
// `ReportDialogHost` once, outside any row.
export { closeReport, openReport, openReportDoorPhoto, reportStore } from "./model/report-store";
export { ReportDialog, type ReportTarget } from "./ui/ReportDialog";
export { ReportDialogHost } from "./ui/ReportDialogHost";
